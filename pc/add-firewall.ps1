# Запустить от имени администратора (правый клик -> «Запуск от имени администратора»)
$ErrorActionPreference = "Stop"

$rules = @(
    @{ Name = "PcPilot Server (TCP 8081)"; Proto = "TCP"; Port = 8081 },
    @{ Name = "PcPilot Discovery (UDP 8082)"; Proto = "UDP"; Port = 8082 }
)

foreach ($r in $rules) {
    $existing = Get-NetFirewallRule -DisplayName $r.Name -ErrorAction SilentlyContinue
    if ($existing) {
        Write-Host ("Уже есть: " + $r.Name)
        continue
    }
    New-NetFirewallRule -DisplayName $r.Name -Direction Inbound -Protocol $r.Proto `
        -LocalPort $r.Port -Action Allow -Profile Any | Out-Null
    Write-Host ("Добавлено: " + $r.Name)
}

Write-Host "Готово: телефон в локальной сети сможет подключаться к PcPilot Server."
