param(
    [string]$ConfigPath = (Join-Path $PSScriptRoot 'ddns.config.json')
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $ConfigPath)) {
    Write-Output "ddns: not configured ($ConfigPath)"
    exit 1
}

$cfg = Get-Content -LiteralPath $ConfigPath -Raw -Encoding UTF8 | ConvertFrom-Json
$domain = [string]$cfg.domain
$token = [string]$cfg.token
$provider = if ($cfg.provider) { [string]$cfg.provider } else { 'duckdns' }

if (-not $domain -or -not $token) {
    Write-Output "ddns: fill domain and token in $ConfigPath"
    exit 1
}

if ($provider -ne 'duckdns') {
    Write-Output "ddns: unknown provider '$provider'"
    exit 1
}

$url = 'https://www.duckdns.org/update?domains=' + [uri]::EscapeDataString($domain) + '&token=' + [uri]::EscapeDataString($token) + '&ip='
$log = Join-Path (Split-Path -Parent $ConfigPath) 'ddns-update.log'
try {
    $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 20
    $text = ([string]$r.Content).Trim()
    Add-Content -LiteralPath $log -Value ((Get-Date -Format 'yyyy-MM-dd HH:mm:ss') + ' ' + $text) -Encoding UTF8
    Write-Output $text
    if ($text -ne 'OK') { exit 2 }
} catch {
    Write-Output ('ddns: error ' + $_.Exception.Message)
    exit 1
}
