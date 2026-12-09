$ErrorActionPreference = 'Stop'
$root = (Resolve-Path 'windows-full-copy/build/input').Path
$stage = Join-Path (Resolve-Path 'windows-full-copy/build').Path 'jpackage-input'
New-Item -ItemType Directory -Force $stage | Out-Null
# Every original compiled class is packaged together. No class selection or source rewrite.
javac -d "$root/classes" windows-full-copy/WindowsEntry.java
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
jar --create --file "$stage/groovio-original.jar" -C "$root/classes" .
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Copy-Item "$root/android-content" "$stage/android-content" -Recurse
Copy-Item "$root/dependencies" "$stage/original-dependencies" -Recurse
Copy-Item "$root/inventory.txt" "$stage/inventory.txt"
Copy-Item LICENSE "$stage/Groovio-LICENSE.txt"
# Keep complete original AARs (resources, assets, native libraries, manifests).
# Expose every JAR and each AAR's JVM classes to the native JVM launcher as well.
$i = 0
Get-ChildItem "$root/dependencies" -Recurse -File | ForEach-Object {
  $item = $_
  if ($item.Extension -eq '.jar') {
    $i++
    Copy-Item $item.FullName "$stage/dep-$i.jar"
  } elseif ($item.Extension -eq '.aar') {
    $temp = Join-Path (Resolve-Path 'windows-full-copy/build').Path "aar-$i"
    $i++
    New-Item -ItemType Directory -Force $temp | Out-Null
    [System.IO.Compression.ZipFile]::ExtractToDirectory($item.FullName, $temp)
    Get-ChildItem $temp -Recurse -Filter '*.jar' -File | ForEach-Object {
      $i++
      Copy-Item $_.FullName "$stage/dep-$i.jar"
    }
    Remove-Item $temp -Recurse -Force
  }
}
$env:GROOVIO_FULL_COPY_INPUT = $stage
New-Item -ItemType Directory -Force 'windows-full-copy/build/package' | Out-Null
# Reuse the existing Windows logo. No UI implementation from the old desktop port.
& windows-wrapper/make-icon.ps1
$icon = (Resolve-Path 'windows-wrapper/groovio.ico').Path
jpackage --type app-image --name Groovio --icon $icon --input $stage --main-jar groovio-original.jar --main-class com.groovio.windowsfull.WindowsEntry --dest windows-full-copy/build/package --app-version "0.1.$env:GITHUB_RUN_NUMBER" --vendor Groovio --add-modules java.se,jdk.unsupported,jdk.crypto.ec,jdk.localedata,jdk.management,jdk.zipfs
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$image = (Resolve-Path 'windows-full-copy/build/package/Groovio').Path
# Verify the packaged original classes are present; startup is intentionally not a release gate.
$original = jar tf "$image/app/groovio-original.jar"
if ($LASTEXITCODE -ne 0 -or $original -notcontains 'com/groovio/app/MainActivity.class' -or $original -notcontains 'com/groovio/app/GroovioApplication.class') { throw 'Original app classes missing' }
$out = New-Item -ItemType Directory -Force 'windows-full-copy/build/out'
$iscc = (Get-Command ISCC.exe -ErrorAction SilentlyContinue).Source
if (!$iscc) { $iscc = Join-Path ${env:ProgramFiles(x86)} 'Inno Setup 6/ISCC.exe' }
if (!(Test-Path $iscc)) { throw 'Inno Setup compiler not found' }
# Isolate this knowingly unadapted experiment from the working Groovio installation.
$script = (Get-Content desktop/windows-installer/Groovio.iss -Raw).Replace('875B9D9B-1B25-4AA6-9B6A-6433FC9DA3BC','D1180ED7-A73D-46DA-8B24-D6612728F5D2').Replace('AppName=Groovio','AppName=Groovio Full Copy (unadapted)').Replace('DefaultDirName={localappdata}\Groovio\Installed','DefaultDirName={localappdata}\Groovio\FullCopy').Replace('DefaultGroupName=Groovio','DefaultGroupName=Groovio Full Copy').Replace('{userprograms}\Groovio','{userprograms}\Groovio Full Copy').Replace('{userdesktop}\Groovio','{userdesktop}\Groovio Full Copy')
$iss = Join-Path (Resolve-Path 'windows-full-copy/build').Path 'FullCopy.iss'
Set-Content $iss $script
& $iscc "/DAppVersion=0.1.$env:GITHUB_RUN_NUMBER" "/DImageSource=$image" "/DAppIcon=$icon" "/O$($out.FullName)" $iss
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Rename-Item "$($out.FullName)/Groovio-Windows-x64-Setup.exe" 'Groovio-Full-Copy-UNADAPTED-Setup.exe'
Copy-Item "$root/inventory.txt" "$($out.FullName)/inventory.txt"
# Record the first unadapted startup failure; do not replace the original application.
$p = Start-Process "$image/Groovio.exe" -PassThru
if (!$p.WaitForExit(30000)) { $p.Kill(); 'Startup did not exit within 30 seconds' | Set-Content "$($out.FullName)/launch-result.txt" }
else { "Startup exit code: $($p.ExitCode)" | Set-Content "$($out.FullName)/launch-result.txt" }
$log = Join-Path $env:LOCALAPPDATA 'Groovio/full-copy-startup.log'
if (Test-Path $log) { Copy-Item $log "$($out.FullName)/full-copy-startup.log" }
