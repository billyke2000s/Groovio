const fs = require("node:fs");
const android = process.argv[2] === "android";
const root = android ? "android/app/src/main/java" : "engine/src";
fs.mkdirSync(root, { recursive: true });
for (const name of "NewPipeDownloader YouTubeMusic InnertubeAudio StreamSelector StreamProbe StreamUserAgents MuxedAudioFallback YouTubeErrors YouTubeLinks TrackMatcher SpotifyLinks SpotifyImporter ChartDiscovery".split(
  " ",
)) {
  fs.copyFileSync(
    "../app/src/main/java/com/groovio/app/online/" + name + ".kt",
    root + "/" + name + ".kt",
  );
}
fs.copyFileSync(
  "../desktop/src/main/kotlin/com/groovio/app/online/DesktopYouTubeAccount.kt",
  root + "/DesktopYouTubeAccount.kt",
);
fs.copyFileSync("engine/Catalogue.kt", root + "/Catalogue.kt");
if (android) {
  const replace = (file, a, b) =>
    fs.writeFileSync(file, fs.readFileSync(file, "utf8").replace(a, b));
  replace(
    "android/build.gradle",
    "classpath 'com.android.tools.build:gradle:8.7.2'",
    "classpath 'com.android.tools.build:gradle:8.7.2'\n        classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21'",
  );
  const file = "android/app/build.gradle";
  if (!fs.readFileSync(file, "utf8").includes("kotlin-android")) {
    replace(
      file,
      "apply plugin: 'com.android.application'",
      "apply plugin: 'com.android.application'\napply plugin: 'kotlin-android'",
    );
    replace(
      file,
      "minSdkVersion rootProject.ext.minSdkVersion",
      "minSdkVersion 26",
    );
    fs.appendFileSync(
      file,
      `
android {
 kotlinOptions { jvmTarget = "21" }
 compileOptions { coreLibraryDesugaringEnabled true }
 packaging { resources.excludes += ['META-INF/DEPENDENCIES','META-INF/LICENSE*','META-INF/NOTICE*'] }
}
repositories { maven { url='https://jitpack.io'; content { includeGroup 'com.github.TeamNewPipe'; includeGroup 'com.github.teamnewpipe' } } }
dependencies {
 coreLibraryDesugaring 'com.android.tools:desugar_jdk_libs_nio:2.1.3'
 implementation 'com.github.teamnewpipe:NewPipeExtractor:v0.27.1'
 implementation 'com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996'
 implementation 'com.squareup.okhttp3:okhttp:4.12.0'
 implementation 'org.nanohttpd:nanohttpd:2.3.1'
}
`,
    );
  }
  fs.copyFileSync(
    "engine/MainActivity.java",
    root + "/com/groovio/preview/MainActivity.java",
  );
  fs.mkdirSync("android/app/src/main/res/xml", { recursive: true });
  fs.writeFileSync(
    "android/app/src/main/res/xml/loopback.xml",
    '<network-security-config><domain-config cleartextTrafficPermitted="true"><domain>127.0.0.1</domain></domain-config></network-security-config>',
  );
  replace(
    "android/app/src/main/AndroidManifest.xml",
    /<application(?! android:networkSecurityConfig)/,
    '<application android:networkSecurityConfig="@xml/loopback"',
  );
}
