param([Parameter(Mandatory=$true)][string]$OutputDirectory)
$ErrorActionPreference='Stop'
# Only the repository's original successful Windows installer is an artwork source.
# Do not substitute stock WiX graphics, generated branding or an unrelated download.
$run = '48178511454'
$artifact = 'Groovio-Windows-x64'
$dir = (New-Item -ItemType Directory -Force $OutputDirectory).FullName
$source = (New-Item -ItemType Directory -Force (Join-Path $dir 'source')).FullName
$old = (New-Item -ItemType Directory -Force (Join-Path $env:RUNNER_TEMP 'groovio-original-installer')).FullName
gh run download $run --repo $env:GITHUB_REPOSITORY --name $artifact --dir $old
if ($LASTEXITCODE -ne 0) { throw 'The original repository installer artifact could not be retrieved' }
$setup = @(Get-ChildItem $old -Recurse -Filter 'Groovio-Windows-x64-Setup.exe')
if ($setup.Count -ne 1) { throw 'Expected exactly one original setup executable' }
$msi = Join-Path $old 'original.msi'
python "$PSScriptRoot/extract-original-msi.py" $setup[0].FullName $msi
if ($LASTEXITCODE -ne 0) { throw 'Cannot extract original MSI; do not guess artwork' }

# Extract the actual binary table streams, read-only. Never launch the old setup.
Add-Type -TypeDefinition @'
using System;
using System.IO;
using System.Text;
using System.Runtime.InteropServices;
public static class OriginalInstallerArtwork {
    [DllImport("msi.dll", CharSet=CharSet.Unicode, EntryPoint="MsiOpenDatabaseW")]
    static extern uint Open(string path, IntPtr mode, out uint db);
    [DllImport("msi.dll", CharSet=CharSet.Unicode, EntryPoint="MsiDatabaseOpenViewW")]
    static extern uint View(uint db, string sql, out uint view);
    [DllImport("msi.dll", EntryPoint="MsiViewExecute")]
    static extern uint Execute(uint view,uint record);
    [DllImport("msi.dll", EntryPoint="MsiViewFetch")]
    static extern uint Fetch(uint view,out uint record);
    [DllImport("msi.dll", CharSet=CharSet.Unicode, EntryPoint="MsiRecordGetStringW")]
    static extern uint GetString(uint rec,uint field,StringBuilder value,ref uint len);
    [DllImport("msi.dll", EntryPoint="MsiRecordReadStream")]
    static extern uint ReadStream(uint rec,uint field,byte[] bytes,ref uint len);
    [DllImport("msi.dll", EntryPoint="MsiCloseHandle")]
    static extern uint Close(uint handle);
    static void Check(uint result) { if(result!=0) throw new IOException("MSI error "+result); }
    public static void Extract(string msi,string folder) {
        uint db=0,view=0;
        Check(Open(msi,IntPtr.Zero,out db));
        try {
            Check(View(db,"SELECT `Name`, `Data` FROM `Binary`",out view));
            Check(Execute(view,0));
            while(true) {
                uint rec;
                uint result=Fetch(view,out rec);
                if(result==259)break;
                Check(result);
                try {
                    uint n=1024;
                    var name=new StringBuilder((int)n);
                    Check(GetString(rec,1,name,ref n));
                    string key=name.ToString();
                    Console.WriteLine("Original Binary entry: "+key);
                    if(!key.Equals("WixUI_Bmp_Dialog",StringComparison.OrdinalIgnoreCase) &&
                       !key.Equals("WixUI_Bmp_Banner",StringComparison.OrdinalIgnoreCase))continue;
                    using(var data=new MemoryStream()) {
                        var buffer=new byte[65536];
                        while(true) {
                            uint count=(uint)buffer.Length;
                            Check(ReadStream(rec,2,buffer,ref count));
                            if(count==0)break;
                            data.Write(buffer,0,(int)count);
                            if(data.Length>16000000)throw new IOException("Unexpected bitmap size");
                        }
                        var bytes=data.ToArray();
                        if(bytes.Length<54 || bytes[0]!=66 || bytes[1]!=77)throw new IOException("Original stream not a BMP");
                        File.WriteAllBytes(Path.Combine(folder,key+".bmp"),bytes);
                    }
                }finally{Close(rec);}
            }
        }finally{if(view!=0)Close(view);Close(db);}
    }
}
'@
[OriginalInstallerArtwork]::Extract($msi,$source)
$dialogPath = Join-Path $source 'WixUI_Bmp_Dialog.bmp'
$bannerPath = Join-Path $source 'WixUI_Bmp_Banner.bmp'
if (!(Test-Path $dialogPath) -or !(Test-Path $bannerPath)) { throw 'Original installer bitmap streams missing. No substitute is permitted.' }
Add-Type -AssemblyName System.Drawing
$dialog = [System.Drawing.Bitmap]::new($dialogPath)
$banner = [System.Drawing.Bitmap]::new($bannerPath)
try {
    Write-Host "Original MSI artwork: dialog $($dialog.Width)x$($dialog.Height), banner $($banner.Width)x$($banner.Height)"
    # Identify the original painted strip: the right side is the blank text area.
    # Keep the original pixels; no resizing, recolouring or new logo drawing.
    $panelWidth=0
    for ($x=0;$x -lt $dialog.Width;$x++) {
        $different=0
        for ($y=0;$y -lt $dialog.Height;$y++) {
            $c=$dialog.GetPixel($x,$y)
            $bg=$dialog.GetPixel(($dialog.Width-1),$y)
            if ($c.ToArgb() -ne $bg.ToArgb()) { $different++ }
        }
        if ($different -gt [Math]::Max(2,$dialog.Height/20)) { $panelWidth=$x+1 }
    }
    if($panelWidth -lt ($dialog.Width/6) -or $panelWidth -gt ($dialog.Width*0.55)) { throw "Cannot identify original left panel unambiguously: $panelWidth" }
    $large=$dialog.Clone([System.Drawing.Rectangle]::new(0,0,$panelWidth,$dialog.Height),[System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    try { $large.Save((Join-Path $dir 'wizard-large.bmp'),[System.Drawing.Imaging.ImageFormat]::Bmp) } finally { $large.Dispose() }
    $side=$banner.Height
    if ($banner.Width -lt $side) { throw 'Unexpected original banner shape' }
    $small=$banner.Clone([System.Drawing.Rectangle]::new(($banner.Width-$side),0,$side,$side),[System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    try { $small.Save((Join-Path $dir 'wizard-small.bmp'),[System.Drawing.Imaging.ImageFormat]::Bmp) } finally { $small.Dispose() }
    Write-Host "Exact pixel crop of original left artwork: $panelWidth x $($dialog.Height)"
    @(
      "Repository: $env:GITHUB_REPOSITORY"
      "Run: $run"
      "Artifact: $artifact (16226163541)"
      "Setup SHA256: $((Get-FileHash $setup[0].FullName).Hash)"
      "Dialog SHA256: $((Get-FileHash $dialogPath).Hash)"
      "Banner SHA256: $((Get-FileHash $bannerPath).Hash)"
      "Left crop: x=0 y=0 width=$panelWidth height=$($dialog.Height)"
    ) | Set-Content (Join-Path $source 'PROVENANCE.txt')
} finally {$dialog.Dispose();$banner.Dispose()}
