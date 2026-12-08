using System.Diagnostics;
using System.IO.Compression;
using System.Net.Http.Json;
using System.Reflection;
using System.Security.Cryptography;
using System.Text.Json;

internal static class Program
{
    const string App = "com.groovio.app";
    const string Avd = "Groovio";
    const string Image = "system-images;android-35;google_apis;x86_64";
    const string Serial = "emulator-5580";
    const string ToolsUrl = "https://dl.google.com/android/repository/commandlinetools-win-15859902_latest.zip";
    const string ToolsSha = "90ae805d20434428bffcb699c290860f19bb5f66a67e6b330067e3de801fb04a";
    static readonly string Root = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Groovio", "android-wrapper");
    static readonly string Sdk = Path.Combine(Root,"sdk");
    static readonly string AvdHome = Path.Combine(Root,"avd");
    static readonly string JavaHome = Path.Combine(Root,"java");
    static readonly string Adb = Path.Combine(Sdk,"platform-tools","adb.exe");
    static readonly string Emulator = Path.Combine(Sdk,"emulator","emulator.exe");
    static readonly HttpClient Http = new() { Timeout = TimeSpan.FromMinutes(45) };
    static readonly string[] DeviceArgs = ["-s",Serial];
    static async Task<int> Main(string[] args)
    {
        if(args.Contains("--verify-embedded-apk")) {
            using var apk = Assembly.GetExecutingAssembly().GetManifestResourceStream("Groovio.apk")!;
            var hash = Convert.ToHexString(SHA256.HashData(apk)).ToLowerInvariant();
            apk.Position=0;
            using var zip=new ZipArchive(apk,ZipArchiveMode.Read);
            if(zip.GetEntry("AndroidManifest.xml")==null || zip.GetEntry("classes.dex")==null) return 1;
            Console.WriteLine(hash);
            return 0;
        }
        if(!OperatingSystem.IsWindows() || !Environment.Is64BitProcess) {
            Console.Error.WriteLine("Groovio requires 64-bit Windows."); return 1;
        }
        Directory.CreateDirectory(Root);
        FileStream launchLock;
        try { launchLock=File.Open(Path.Combine(Root,"launch.lock"),FileMode.OpenOrCreate,FileAccess.ReadWrite,FileShare.None); }
        catch(IOException) { Console.WriteLine("Groovio is already starting."); return 0; }
        using var heldLock=launchLock;
        try {
            Console.Title="Groovio";
            Console.WriteLine("Groovio — original Android application");
            Configure();
            if(!RuntimeReady()) {
                Console.WriteLine("First launch needs the official Android SDK, emulator, Android 15 image and Java. This can use several GB of disk space. No Windows features or reboot will be requested.");
                Console.Write("Download and set up the runtime? [Y/N] ");
                if(!string.Equals(Console.ReadLine()?.Trim(),"y",StringComparison.OrdinalIgnoreCase)) return 0;
                await PrepareRuntime();
            }
            string apk=ExtractApk(out string digest);
            await OpenDevice();
            string installed=Path.Combine(Root,"installed-apk.sha256");
            var package=await Run(Adb,DeviceArgs.Concat(["shell","pm","path",App]).ToArray(),timeout:30,allowFailure:true);
            if(!File.Exists(installed) || File.ReadAllText(installed).Trim()!=digest || !package.Output.Contains("package:")) {
                Console.WriteLine("Installing the original APK (existing Android app data is preserved)...");
                var result=await Run(Adb,DeviceArgs.Concat(["install","-r",apk]).ToArray(),timeout:180);
                if(!result.Output.Contains("Success")) throw new Exception("APK installation did not report success: "+result.Output);
                File.WriteAllText(installed,digest);
            }
            var launch=await Run(Adb,DeviceArgs.Concat(["shell","monkey","-p",App,"-c","android.intent.category.LAUNCHER","1"]).ToArray(),timeout:30);
            if(!launch.Output.Contains("Events injected: 1")) throw new Exception("Android could not launch Groovio: "+launch.Output);
            Console.WriteLine("Groovio opened.");
            return 0;
        } catch(Exception e) {
            Log(e.ToString());
            Console.Error.WriteLine(e.Message);
            Console.Error.WriteLine("Log: "+Path.Combine(Root,"launcher.log"));
            Console.Write("Press Enter to close."); Console.ReadLine(); return 1;
        }
    }
    static void Configure() {
        Directory.CreateDirectory(Sdk);
        Directory.CreateDirectory(AvdHome);
        Environment.SetEnvironmentVariable("ANDROID_HOME",Sdk);
        Environment.SetEnvironmentVariable("ANDROID_SDK_ROOT",Sdk);
        Environment.SetEnvironmentVariable("ANDROID_AVD_HOME",AvdHome);
        Environment.SetEnvironmentVariable("ANDROID_USER_HOME",Path.Combine(Root,"android-user"));
        Environment.SetEnvironmentVariable("JAVA_HOME",JavaHome);
        Environment.SetEnvironmentVariable("PATH",Path.Combine(JavaHome,"bin")+";"+Environment.GetEnvironmentVariable("PATH"));
    }
    static bool RuntimeReady() => File.Exists(Adb) && File.Exists(Emulator) && File.Exists(Path.Combine(AvdHome,Avd+".ini")) && File.Exists(Path.Combine(Sdk,"system-images","android-35","google_apis","x86_64","system.img"));
    static async Task PrepareRuntime() {
        if(!File.Exists(Path.Combine(JavaHome,"bin","java.exe"))) {
            Console.WriteLine("Downloading Java 21 from Eclipse Adoptium...");
            using var data=await Http.GetFromJsonAsync<JsonDocument>("https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=x64&image_type=jdk&os=windows&vendor=eclipse");
            var pkg=data!.RootElement[0].GetProperty("binary").GetProperty("package");
            var url=pkg.GetProperty("link").GetString()!;
            var sha=pkg.GetProperty("checksum").GetString()!;
            if(!url.StartsWith("https://github.com/adoptium/temurin21-binaries/releases/download/",StringComparison.Ordinal)) throw new Exception("Unexpected Java download URL");
            await InstallZip(url,sha,JavaHome, singleDirectory:true);
        }
        var tools=Path.Combine(Sdk,"cmdline-tools","latest");
        if(!File.Exists(Path.Combine(tools,"bin","sdkmanager.bat"))) {
            Console.WriteLine("Downloading verified Android command-line tools...");
            await InstallZip(ToolsUrl,ToolsSha,tools,singleDirectory:true);
        }
        Console.WriteLine("Review the Android SDK licence prompts and accept them if you agree.");
        await Batch(Path.Combine(tools,"bin","sdkmanager.bat"),["--licenses"],interactive:true,timeout:900);
        await Batch(Path.Combine(tools,"bin","sdkmanager.bat"),["platform-tools","emulator",Image],interactive:true,timeout:3600);
        var ini=Path.Combine(AvdHome,Avd+".ini");
        if(!File.Exists(ini)) {
            await Batch(Path.Combine(tools,"bin","avdmanager.bat"),["create","avd","--name",Avd,"--package",Image,"--device","pixel_6"],input:"no\n",timeout:120);
        }
        var cfg=Path.Combine(AvdHome,Avd+".avd","config.ini");
        if(File.Exists(cfg)) {
            var lines=File.ReadAllLines(cfg).Where(l=>!new[]{"hw.ramSize=","hw.cpu.ncore=","hw.lcd.width=","hw.lcd.height=","hw.lcd.density=","skin.name=","skin.path=","showDeviceFrame="}.Any(prefix=>l.StartsWith(prefix,StringComparison.Ordinal)));
            File.WriteAllLines(cfg,lines.Concat(["hw.ramSize=3072","hw.cpu.ncore=4","hw.lcd.width=720","hw.lcd.height=1280","hw.lcd.density=320","skin.name=720x1280","skin.path=_no_skin","showDeviceFrame=no"]));
        }
        if(!RuntimeReady()) throw new Exception("Android runtime installation is incomplete. Rerun Groovio to finish.");
    }
    static async Task InstallZip(string url,string sha,string destination,bool singleDirectory) {
        if(sha.Length!=64 || !sha.All(Uri.IsHexDigit)) throw new Exception("Invalid runtime checksum");
        string temp=Path.Combine(Root,"download-"+Guid.NewGuid().ToString("N")+".zip");
        string stage=Path.Combine(Root,"extract-"+Guid.NewGuid().ToString("N"));
        try {
            using var res=await Http.GetAsync(url,HttpCompletionOption.ResponseHeadersRead);
            res.EnsureSuccessStatusCode();
            await using(var stream=await res.Content.ReadAsStreamAsync())
            await using(var output=File.Create(temp)) { await stream.CopyToAsync(output); }
            using(var stream=File.OpenRead(temp)) {
                if(!Convert.ToHexString(SHA256.HashData(stream)).Equals(sha,StringComparison.OrdinalIgnoreCase)) throw new Exception("Runtime download checksum mismatch");
            }
            Directory.CreateDirectory(stage);
            ZipFile.ExtractToDirectory(temp,stage);
            string source=singleDirectory? Directory.GetDirectories(stage).Single():stage;
            Directory.CreateDirectory(Path.GetDirectoryName(destination)!);
            if(Directory.Exists(destination)) Directory.Delete(destination,true); // only our incomplete runtime directory
            Directory.Move(source,destination);
        } finally {
            if(File.Exists(temp)) File.Delete(temp);
            if(Directory.Exists(stage)) Directory.Delete(stage,true);
        }
    }
    static string ExtractApk(out string hash) {
        using var input=Assembly.GetExecutingAssembly().GetManifestResourceStream("Groovio.apk") ?? throw new Exception("Missing embedded APK");
        hash=Convert.ToHexString(SHA256.HashData(input)).ToLowerInvariant();
        var dir=Path.Combine(Root,"apk"); Directory.CreateDirectory(dir);
        var file=Path.Combine(dir,hash+".apk");
        if(!File.Exists(file) || !HashMatches(file,hash)) {
            input.Position=0;
            var temp=file+".part";
            using(var output=File.Create(temp)) input.CopyTo(output);
            File.Move(temp,file,true);
        }
        using(var license=Assembly.GetExecutingAssembly().GetManifestResourceStream("Groovio.LICENSE"))
        using(var output=File.Create(Path.Combine(Root,"LICENSE.txt"))) license?.CopyTo(output);
        return file;
    }
    static bool HashMatches(string file,string expected) { using var stream=File.OpenRead(file); return Convert.ToHexString(SHA256.HashData(stream)).Equals(expected,StringComparison.OrdinalIgnoreCase); }
    static async Task OpenDevice() {
        await Run(Adb,["start-server"],timeout:30);
        var devices=await Run(Adb,["devices"],timeout:30);
        if(devices.Output.Split('\n').Any(l=>l.StartsWith(Serial+"\t",StringComparison.Ordinal))) {
            var name=await Run(Adb,DeviceArgs.Concat(["emu","avd","name"]).ToArray(),timeout:15,allowFailure:true);
            if(!name.Output.Split('\n').Any(l=>l.Trim()==Avd)) throw new Exception("The dedicated emulator port 5580 is occupied by another Android device. Close that emulator before launching Groovio.");
        } else {
            Console.WriteLine("Starting the Android runtime...");
            var accel=await Run(Emulator,["-accel-check"],timeout:30,allowFailure:true);
            var cmd=new List<string>{"-avd",Avd,"-port","5580","-no-boot-anim","-gpu","auto","-no-metrics"};
            if(accel.Exit!=0 || !accel.Output.Contains("accel:\n0",StringComparison.Ordinal) && !accel.Output.Contains("accel:\r\n0",StringComparison.Ordinal)) {
                Console.WriteLine("Hardware acceleration is unavailable or could not be confirmed. Trying software emulation without changing Windows settings.");
                cmd.AddRange(["-accel","off"]);
            }
            var psi=Info(Emulator,cmd.ToArray(),false);
            psi.CreateNoWindow=true;
            using var launched = Process.Start(psi) ?? throw new Exception("Cannot launch Android emulator");
        }
        Console.WriteLine("Waiting for Android to finish booting...");
        var deadline=DateTime.UtcNow.AddMinutes(8);
        while(DateTime.UtcNow<deadline) {
            var name=await Run(Adb,DeviceArgs.Concat(["emu","avd","name"]).ToArray(),timeout:10,allowFailure:true);
            if(name.Exit==0 && name.Output.Split('\n').Any(l=>l.Trim()==Avd)) {
                var boot=await Run(Adb,DeviceArgs.Concat(["shell","getprop","sys.boot_completed"]).ToArray(),timeout:15,allowFailure:true);
                if(boot.Output.Trim()=="1") return;
            }
            await Task.Delay(1500);
        }
        throw new Exception("Android did not finish booting. See the emulator window and check Windows virtualization support. No system changes were made.");
    }
    static ProcessStartInfo Info(string exe,string[] args,bool capture) {
        var p=new ProcessStartInfo(exe) { UseShellExecute=false, CreateNoWindow=capture, RedirectStandardOutput=capture, RedirectStandardError=capture };
        foreach(var a in args) p.ArgumentList.Add(a);
        return p;
    }
    record Result(int Exit,string Output);
    static async Task<Result> Run(string exe,string[] args,int timeout=60,bool allowFailure=false) {
        using var p=Process.Start(Info(exe,args,true)) ?? throw new Exception("Could not start "+exe);
        var stdout=p.StandardOutput.ReadToEndAsync();
        var stderr=p.StandardError.ReadToEndAsync();
        using var cts=new CancellationTokenSource(TimeSpan.FromSeconds(timeout));
        try { await p.WaitForExitAsync(cts.Token); }
        catch(OperationCanceledException) { try { p.Kill(); } catch {} if(allowFailure) return new Result(-1,"Timed out"); throw new Exception(Path.GetFileName(exe)+" timed out."); }
        var output=(await stdout)+(await stderr); Log(Path.GetFileName(exe)+": "+output);
        if(p.ExitCode!=0 && !allowFailure) throw new Exception(Path.GetFileName(exe)+" failed: "+output);
        return new Result(p.ExitCode,output);
    }
    static async Task Batch(string bat,string[] args,bool interactive=false,string? input=null,int timeout=600) {
        // cmd invokes the official SDK batch entry point; no arbitrary user arguments are interpreted.
        var p=new ProcessStartInfo(Environment.GetEnvironmentVariable("ComSpec")??"cmd.exe") {
            UseShellExecute=false, Arguments="/d /s /c \"\"%GROOVIO_SDK_TOOL%\" "+string.Join(" ",args.Select(a=>"\""+a+"\""))+"\"",
            RedirectStandardInput=input!=null
        };
        p.Environment["GROOVIO_SDK_TOOL"]=bat;
        using var process=Process.Start(p)??throw new Exception("Could not start "+bat);
        if(input!=null) { await process.StandardInput.WriteAsync(input); process.StandardInput.Close(); }
        using var cts=new CancellationTokenSource(TimeSpan.FromSeconds(timeout));
        try { await process.WaitForExitAsync(cts.Token); }
        catch(OperationCanceledException) { try { process.Kill(true); } catch {} throw new Exception("Android SDK setup timed out."); }
        if(process.ExitCode!=0) throw new Exception(Path.GetFileName(bat)+" failed ("+process.ExitCode+").");
    }
    static void Log(string message) {
        try { File.AppendAllText(Path.Combine(Root,"launcher.log"),DateTimeOffset.Now+" "+message+"\n"); } catch {}
    }
}
