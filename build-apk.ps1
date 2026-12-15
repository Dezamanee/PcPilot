$ErrorActionPreference = "Stop"
$Sdk = "C:\Users\kiree\android-sdk"
$JavaHome = "C:\Program Files\Java\jdk-17"
$Btv = "34.0.0"
$BuildTools = Join-Path $Sdk "build-tools\$Btv"
$Platform = Join-Path $Sdk "platforms\android-34\android.jar"
$Src = "C:\Users\kiree\PcPilot\android"
$Out = "C:\Users\kiree\PcPilot\build\android"
$Dist = "C:\Users\kiree\PcPilot\dist"

$env:JAVA_HOME = $JavaHome
$env:PATH = "$JavaHome\bin;$BuildTools;$env:PATH"

Write-Host "== 1/6 Подготовка каталогов"
if (Test-Path $Out) { Remove-Item $Out -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$Out\res\values", "$Out\gen", "$Out\classes", "$Out\dex" | Out-Null
if (-not (Test-Path $Dist)) { New-Item -ItemType Directory -Force -Path $Dist | Out-Null }

$versionCode = "1"
$versionName = "1.0"
$verFile = Join-Path (Split-Path $Src -Parent) "version.json"
if (Test-Path $verFile) {
    $ver = Get-Content $verFile -Raw -Encoding UTF8 | ConvertFrom-Json
    $versionCode = [string]$ver.versionCode
    $versionName = [string]$ver.versionName
}
Write-Host "== 2/6 aapt2 compile + link (version $versionName / $versionCode)"
& "$BuildTools\aapt2.exe" compile -o "$Out\res.zip" --dir "$Src\res"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }
& "$BuildTools\aapt2.exe" link -o "$Out\base.apk" -I $Platform --manifest "$Src\AndroidManifest.xml" `
    -R "$Out\res.zip" --auto-add-overlay --java "$Out\gen" --min-sdk-version 26 --target-sdk-version 34 `
    --version-code $versionCode --version-name $versionName
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "== 3/6 javac"
$sources = @(Get-ChildItem "$Src\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$sources += @(Get-ChildItem "$Out\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$argFile = "$Out\javac.txt"
$sources | Set-Content $argFile -Encoding ASCII
$prevEap = $ErrorActionPreference
$ErrorActionPreference = "Continue"
& "$JavaHome\bin\javac.exe" -source 8 -target 8 -encoding UTF-8 -Xlint:-options `
    -cp $Platform -d "$Out\classes" "@$argFile" 2>&1 | ForEach-Object { Write-Host $_ }
$javacCode = $LASTEXITCODE
$ErrorActionPreference = $prevEap
if ($javacCode -ne 0) { throw "javac failed" }

Write-Host "== 4/6 d8"
$classFiles = @(Get-ChildItem "$Out\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName })
& "$BuildTools\d8.bat" --release --min-api 26 --lib $Platform --output "$Out\dex" @classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "== 5/6 складываю dex в apk"
Copy-Item "$Out\base.apk" "$Out\unaligned.apk" -Force
Push-Location "$Out\dex"
try {
    & "$JavaHome\bin\jar.exe" --update --file "$Out\unaligned.apk" classes.dex
} finally { Pop-Location }
if ($LASTEXITCODE -ne 0) { throw "jar update failed" }

Write-Host "== 6/6 zipalign + подпись"
$KeyDir = Join-Path (Split-Path $Src -Parent) "keys"
if (-not (Test-Path $KeyDir)) { New-Item -ItemType Directory -Force -Path $KeyDir | Out-Null }
$ks = Join-Path $KeyDir "pcpilot.jks"
$keytool = "$JavaHome\bin\keytool.exe"
if (-not (Test-Path $ks)) {
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    & $keytool -genkeypair -keystore $ks -storepass android -keypass android -alias pcpilot `
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=PcPilot, OU=Dev, O=PcPilot, L=, S=, C=RU" 2>$null | Out-Null
    $code = $LASTEXITCODE
    $ErrorActionPreference = $prevEap
    if ($code -ne 0) { throw "keytool failed" }
}

& "$BuildTools\zipalign.exe" -f -p 4 "$Out\unaligned.apk" "$Out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

& "$BuildTools\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android `
    --ks-key-alias pcpilot --out "$Dist\PcPilot.apk" "$Out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

& "$BuildTools\apksigner.bat" verify "$Dist\PcPilot.apk"
Write-Host ""
Write-Host ""; Write-Host ("READY: " + $Dist + "\PcPilot.apk")