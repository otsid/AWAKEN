param([string]$Stage,[string]$Sdk,[switch]$PublicApk)
$ErrorActionPreference='Stop'
$roots=@($env:ANDROID_NDK_HOME,"$Sdk/ndk/27.2.12479018","$pwd/out/android-ndk-r27c")
$clang=$roots | Where-Object {$_} | ForEach-Object {"$_/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe"} |
    Where-Object {Test-Path -LiteralPath $_} | Select-Object -First 1
if(!$clang){throw 'Install Android NDK r27c or set ANDROID_NDK_HOME.'}
$targets=[ordered]@{'arm64-v8a'='aarch64';'armeabi-v7a'='armv7a';'x86_64'='x86_64'}
if($PublicApk){$targets['x86']='i686'}
$files=@(Get-ChildItem app/src/main/cpp -Recurse -Filter '*.c' -File | Sort-Object FullName | ForEach-Object {$_.FullName})
foreach($abi in $targets.Keys){
    $dir="$Stage/telemetry/lib/$abi"
    $null=New-Item -Force -ItemType Directory -Path $dir
    $target="$($targets[$abi])-linux-android"
    if($abi -eq 'armeabi-v7a'){$target+='eabi'}
    & $clang "--target=$($target)26" -Iapp/src/main/cpp/esp32 -std=c11 -O2 -fPIC -shared -fvisibility=hidden -ffunction-sections -fdata-sections -fstack-protector-strong -D_FORTIFY_SOURCE=2 '-Wl,--no-undefined,--gc-sections,-z,max-page-size=16384,-soname,libawaken_telemetry.so' -o "$dir/libawaken_telemetry.so" @files -lm
    if($LASTEXITCODE){throw "Telemetry build failed for $abi"}
}
