# Shared by the APK build and the offline QR fixtures. Cache only verified artifacts.
$ErrorActionPreference='Stop'
. "$PSScriptRoot/Hash.ps1"
$dir=Join-Path $PSScriptRoot '../out/qr'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$jar=Join-Path $dir 'core-3.5.3.jar'
$expected='8D8064C1636FDAEF7189DD9055C7D59950A8940A12F2293956446EC3C109FD82'
if(!(Test-Path -LiteralPath $jar -PathType Leaf)){
    $part="$jar.$PID.part"
    try{
        & curl.exe -fsSL --max-time 120 'https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar' -o $part
        if($LASTEXITCODE){throw 'ZXing download failed'}
        if((Get-AwakenSha256 $part) -ne $expected){throw 'ZXing checksum mismatch'}
        Move-Item -LiteralPath $part -Destination $jar
    }finally{
        if(Test-Path -LiteralPath $part){Remove-Item -LiteralPath $part}
    }
}
if((Get-AwakenSha256 $jar) -ne $expected){throw 'Cached ZXing checksum mismatch'}
(Resolve-Path -LiteralPath $jar).Path
