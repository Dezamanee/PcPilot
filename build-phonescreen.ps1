$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$Proj = Join-Path $Root "pc\PcPilot.PhoneScreen\PcPilot.PhoneScreen.csproj"
$Out = Join-Path $Root "dist\phonescreen"

if (Test-Path $Out) { Remove-Item $Out -Recurse -Force }
dotnet publish $Proj -c Release -o $Out --nologo 2>&1 | ForEach-Object { Write-Host $_ }
if ($LASTEXITCODE -ne 0) { throw "dotnet publish failed" }

Write-Host ""
Write-Host ("READY: " + $Out + "\PcPilot.PhoneScreen.exe")
