# Windows source build. Only the local development certificate is used.
$ErrorActionPreference='Stop'
. "$PSScriptRoot/tools/Hash.ps1"
function Invoke-AwakenTool($exe){ & $exe @args; if($LASTEXITCODE){throw "$exe failed ($LASTEXITCODE)"} }
Push-Location $PSScriptRoot
try{
    $jdk=@($env:JAVA_HOME,"$env:ProgramFiles\Android\Android Studio\jbr") |
        Where-Object {$_ -and (Test-Path "$_\bin\javac.exe")} | Select-Object -First 1
    if($jdk){$env:JAVA_HOME=$jdk;$env:Path="$jdk\bin;$env:Path"}
    $sdk=@($env:ANDROID_HOME,$env:ANDROID_SDK_ROOT,"$env:LOCALAPPDATA\Android\Sdk") |
        Where-Object {$_ -and (Test-Path "$_\platforms\android-35\android.jar")} | Select-Object -First 1
    if(!$sdk){throw 'Install SDK platform 35 or set ANDROID_HOME.'}
    $bt="$sdk\build-tools\35.0.0"
    $jar="$sdk\platforms\android-35\android.jar"
    $version=ConvertFrom-StringData (Get-Content app/version.properties -Raw -Encoding UTF8)
    $name="$($version.publicVersionName)-dev"
    $stage="out/build-$([Guid]::NewGuid().ToString('N'))"
    $null=New-Item -ItemType Directory -Force -Path "$stage/classes","$stage/tests","$stage/dex",'out/test-deps'
    $qr=& ./tools/Resolve-ZXing.ps1
    $json='out/test-deps/android-json.jar'
    if(!(Test-Path $json)){
        Invoke-AwakenTool curl.exe -fsSL --max-time 120 'https://repo.maven.apache.org/maven2/com/vaadin/external/google/android-json/0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar' -o "$stage/json.jar"
        if((Get-AwakenSha256 "$stage/json.jar") -ne 'DFB7BAE2F404CFE0B72B4D23944698CB716B7665171812A0A4D0F5926C0FAC79'){throw 'Invalid Android JSON jar'}
        Move-Item -LiteralPath "$stage/json.jar" -Destination $json
    }
    if((Get-AwakenSha256 $json) -ne 'DFB7BAE2F404CFE0B72B4D23944698CB716B7665171812A0A4D0F5926C0FAC79'){throw 'Invalid Android JSON jar'}
    $sources=foreach($file in Get-Content -Encoding UTF8 app/sources.txt){
        if($file -notmatch '^[A-Za-z][A-Za-z0-9_]*\.java$'){throw 'Invalid source file name'}
        "app/src/main/java/local/roaddeck/$file"
    }
    $sources+=@('app/src/public/java/local/roaddeck/PublicServices.java','config/example/RoadDeckLocal.java','config/example-login/VehicleLoginProvider.java')
    Invoke-AwakenTool javac --release 8 '-Xlint:-options' -encoding UTF-8 -cp "$jar;$qr" -d "$stage/classes" @sources
    $cp="$stage/classes;$json;$qr;$jar"
    $tests=@(Get-ChildItem tests -Filter '*Check.java' -File)
    $files=@($tests.FullName)
    Invoke-AwakenTool javac --release 8 '-Xlint:-options' -encoding UTF-8 -cp $cp -d "$stage/tests" @files
    foreach($test in $tests){
        $parameters=@()
        if($test.BaseName -eq 'PublicVehicleCheck'){$parameters=@('false','false')}
        Invoke-AwakenTool java -ea -cp "$stage/tests;$cp" "local.roaddeck.$($test.BaseName)" @parameters
    }
    Invoke-AwakenTool "$bt\aapt2.exe" compile --dir app/src/main/res -o "$stage/res.zip"
    Invoke-AwakenTool "$bt\aapt2.exe" link -I $jar "$stage/res.zip" --manifest app/src/main/AndroidManifest.xml --min-sdk-version 26 --target-sdk-version 35 --version-code $version.versionCode --version-name $name -o "$stage/base.apk"
    Invoke-AwakenTool jar cf "$stage/classes.jar" -C "$stage/classes" .
    Invoke-AwakenTool "$bt\d8.bat" --lib $jar --min-api 26 --output "$stage/dex" "$stage/classes.jar" $qr
    & ./tools/Build-Telemetry.ps1 -Stage $stage -Sdk $sdk -PublicApk
    Invoke-AwakenTool jar uf "$stage/base.apk" -C "$stage/dex" . -C "$stage/telemetry" lib -C app/src/main assets/awaken/edition -C app/src/main assets/licenses -C app/src/main assets/dials/mist/Oxanium.ttf -C app/src/main assets/dials/mist/OFL.txt
    Invoke-AwakenTool "$bt\zipalign.exe" -f -P 16 4 "$stage/base.apk" "$stage/aligned.apk"
    # Android debug convention. Never use this keystore for distributing a release.
    $ks='out/awaken-dev.jks'
    if(!(Test-Path $ks)){
        Invoke-AwakenTool keytool -genkeypair -keystore $ks -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android -dname 'CN=Android Debug,O=Android,C=US'
    }
    Invoke-AwakenTool "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --out "$stage/dev.apk" "$stage/aligned.apk"
    Invoke-AwakenTool "$bt\apksigner.bat" verify "$stage/dev.apk"
    Invoke-AwakenTool "$bt\zipalign.exe" -c -P 16 4 "$stage/dev.apk"
    $identity=& "$bt\aapt2.exe" dump badging "$stage/dev.apk"
    if($LASTEXITCODE -or !$identity[0].StartsWith("package: name='io.github.otsid.awaken.source'") -or !($identity -match "^launchable-activity: name='local.roaddeck.Main'")){throw 'Unexpected manifest'}
    Copy-Item -LiteralPath "$stage/dev.apk" -Destination 'out/AWAKEN-dev.apk' -Force
    Write-Host "Verified AWAKEN Dev $name ($($tests.Count) test suites) out/AWAKEN-dev.apk"
}finally{Pop-Location}
