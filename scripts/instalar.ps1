# Instala o launcher no projetor HY320 pelo ADB por Wi-Fi.
# Cada ajuste opcional é perguntado antes; o valor original fica anotado em
# alteracoes.txt (nesta pasta) para o desfazer.ps1 poder voltar atrás.
#
# Uso: clique duas vezes em instalar.bat, ou rode
#   powershell -ExecutionPolicy Bypass -File instalar.ps1

$ErrorActionPreference = 'Stop'
$Here = Split-Path -Parent $MyInvocation.MyCommand.Path
$Pkg = 'dev.hy320.launcher'
$Kbd = 'dev.hy320.keyboard'
$StateFile = Join-Path $Here 'alteracoes.txt'

function Find-Adb {
    $local = Join-Path $Here 'adb.exe'
    if (Test-Path $local) { return $local }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    # ADB instalado pelo winget ainda fora do PATH deste terminal
    $winget = Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages" -Filter 'Google.PlatformTools*' -Directory -ErrorAction SilentlyContinue |
        ForEach-Object { Join-Path $_.FullName 'platform-tools\adb.exe' } | Where-Object { Test-Path $_ } | Select-Object -First 1
    if ($winget) { return $winget }
    Write-Host 'ADB não encontrado. Instale com "winget install Google.PlatformTools"' -ForegroundColor Red
    Write-Host 'ou baixe o "SDK Platform-Tools" e coloque o adb.exe nesta pasta:'
    Write-Host '  https://developer.android.com/tools/releases/platform-tools'
    exit 1
}

function Ask([string]$question) {
    $answer = Read-Host "$question [s/N]"
    return $answer -match '^[sSyY]'
}

function Adb { & $script:AdbExe -s $script:Device @args }
function Shell([string]$command) { (Adb shell $command | Out-String).Trim() }

# Anota o valor original só na primeira vez, para não perder o de fábrica ao rodar de novo
function Save-Original([string]$key, [string]$value) {
    if ((Test-Path $StateFile) -and (Select-String -Path $StateFile -Pattern "^$([regex]::Escape($key))=" -Quiet)) { return }
    Add-Content -Path $StateFile -Value "$key=$value" -Encoding UTF8
}

# Procura na rede local aparelhos com o ADB ligado (porta 5555). Só redes /24 deste PC.
function Find-Projector {
    $prefixes = @(Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway } |
        ForEach-Object { ($_.IPv4Address.IPAddress -split '\.')[0..2] -join '.' } | Select-Object -Unique)
    $found = @()
    foreach ($prefix in $prefixes) {
        Write-Host "Procurando em $prefix.1-254 ..."
        $tries = foreach ($i in 1..254) {
            $client = New-Object System.Net.Sockets.TcpClient
            [pscustomobject]@{ Ip = "$prefix.$i"; Client = $client; Task = $client.ConnectAsync("$prefix.$i", 5555) }
        }
        Start-Sleep -Milliseconds 2500
        foreach ($t in $tries) {
            if ($t.Task.Status -eq 'RanToCompletion' -and $t.Client.Connected) { $found += $t.Ip }
            $t.Client.Close()
        }
    }
    return $found
}

$AdbExe = Find-Adb
Write-Host ''
Write-Host '=== Launcher HY320: instalação ===' -ForegroundColor Cyan
Write-Host 'No projetor, a depuração por rede (ADB) precisa estar ligada. Veja o README.'
Write-Host ''

$ip = Read-Host 'IP do projetor (Enter para procurar na rede)'
if (-not $ip) {
    $found = @(Find-Projector)
    if (-not $found) {
        Write-Host 'Nenhum aparelho encontrado. Confira se a depuração está ligada e digite o IP.' -ForegroundColor Red
        exit 1
    }
    Write-Host "Aparelhos com o ADB ligado: $($found -join ', ')"
    $ip = if ($found.Count -eq 1) { $found[0] } else { Read-Host 'Qual deles?' }
}
$Device = if ($ip -match ':') { $ip } else { "${ip}:5555" }
& $AdbExe connect $Device | Out-Host
Write-Host 'Se o projetor perguntar "Permitir depuração", escolha Permitir (marque "Sempre").'
for ($i = 0; $i -lt 30; $i++) {
    $state = (& $AdbExe -s $Device get-state 2>$null | Out-String).Trim()
    if ($state -eq 'device') { break }
    Start-Sleep -Seconds 1
}
if ($state -ne 'device') { Write-Host "Não foi possível conectar em $Device." -ForegroundColor Red; exit 1 }

# Trava de segurança: confere se é mesmo o projetor (chip Allwinner H713, Android 11)
$model = Shell 'getprop ro.product.model'
$hardware = Shell 'getprop ro.hardware'
$sdk = Shell 'getprop ro.build.version.sdk'
Write-Host "Conectado: $model (placa $hardware, Android API $sdk)"
if ($hardware -ne 'sun50iw12p1' -or $sdk -ne '30') {
    Write-Host 'ATENÇÃO: este aparelho não parece ser o HY320 (esperado: placa sun50iw12p1, Android 11).' -ForegroundColor Yellow
    if (-not (Ask 'Continuar mesmo assim?')) { exit 1 }
}

# 1. Instalar o APK do launcher (o do teclado é instalado mais adiante, se você quiser)
$apks = Get-ChildItem -Path $Here -Filter '*.apk' | Sort-Object LastWriteTime -Descending
$apk = $apks | Where-Object { $_.Name -notmatch 'teclado|keyboard' } | Select-Object -First 1
$kbdApk = $apks | Where-Object { $_.Name -match 'teclado|keyboard' } | Select-Object -First 1
if (-not $apk) { Write-Host 'Coloque o arquivo .apk do launcher nesta pasta.' -ForegroundColor Red; exit 1 }
Write-Host "`n1. Instalando $($apk.Name)..."
$out = (Adb install -r $apk.FullName 2>&1 | Out-String)
Write-Host $out.Trim()
if ($out -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE') {
    Write-Host 'Há uma versão com outra assinatura instalada. Rode o desfazer.ps1 (passo de remover o launcher) e tente de novo.' -ForegroundColor Red
    exit 1
}
if ($out -notmatch 'Success') { exit 1 }

# 2. Permissões: ler as imagens próprias e manter o Filtro do controle ligado
Write-Host '2. Concedendo permissões (imagens e Filtro do controle)...'
Shell "pm grant $Pkg android.permission.READ_EXTERNAL_STORAGE" | Out-Null
Shell "pm grant $Pkg android.permission.WRITE_SECURE_SETTINGS" | Out-Null

# 3. Tela inicial padrão
Write-Host '3. Definindo como tela inicial...'
$homeOut = Shell 'cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN'
$currentHome = ($homeOut -split "`n")[-1].Trim()
if ($currentHome -and $currentHome -notmatch $Pkg) { Save-Original 'home' $currentHome }
Shell "cmd package set-home-activity $Pkg/.MainActivity" | Out-Null

Write-Host "`n--- Ajustes opcionais (recomendados no HY320) ---" -ForegroundColor Cyan

$sound = Shell 'settings get system sound_effects_enabled'
if ($sound -ne '0' -and (Ask 'Desligar o som de clique das teclas? (reduz travadas do controle)')) {
    Save-Original 'sound_effects_enabled' $sound
    Shell 'settings put system sound_effects_enabled 0' | Out-Null
}
$cec = Shell 'settings get global hdmi_control_enabled'
if ($cec -ne '0' -and (Ask 'Desligar o HDMI-CEC? (o projetor deixa de consultar o HDMI a cada 30 s)')) {
    Save-Original 'hdmi_control_enabled' $cec
    Shell 'settings put global hdmi_control_enabled 0' | Out-Null
}
$usb = Shell 'getprop persist.sys.usb0device'
if ($usb -eq '1' -and (Ask 'Corrigir a porta USB para reconhecer pendrives? (vem de fábrica em modo dispositivo)')) {
    Save-Original 'persist.sys.usb0device' $usb
    Shell 'setprop persist.sys.usb0device 0' | Out-Null
}
$anim = Shell 'settings get global window_animation_scale'
if ($anim -ne '0.5' -and (Ask 'Deixar as animações do sistema 2x mais rápidas? (0.5x)')) {
    foreach ($key in 'window_animation_scale', 'transition_animation_scale', 'animator_duration_scale') {
        Save-Original $key (Shell "settings get global $key")
        Shell "settings put global $key 0.5" | Out-Null
    }
}
$verbose = Shell 'settings get global wifi_verbose_logging_enabled'
if ($verbose -eq '1' -and (Ask 'Desligar o log detalhado do Wi-Fi? (grava no log a cada 3 s)')) {
    Save-Original 'wifi_verbose_logging_enabled' $verbose
    Shell 'cmd wifi set-verbose-logging disabled' | Out-Null
}
$bt = Shell 'settings get global bluetooth_on'
if ($bt -ne '0' -and (Ask 'Fazer o Bluetooth iniciar desligado? (economiza ~25 MB; religue nas Configurações quando usar)')) {
    Save-Original 'bluetooth_on' $bt
    Shell 'settings put global bluetooth_on 0' | Out-Null
}

# Bloqueio de anúncios pelo DNS privado do Android (não instala nada no projetor)
if (Ask 'Bloquear anúncios e rastreadores em todos os apps? (DNS privado, nível máximo)') {
    Save-Original 'private_dns_mode' (Shell 'settings get global private_dns_mode')
    Save-Original 'private_dns_specifier' (Shell 'settings get global private_dns_specifier')
    Save-Original 'ntp_server' (Shell 'settings get global ntp_server')
    # O DNS privado exige o relógio certo; hora por IP não depende de DNS (time1.google.com)
    Shell 'settings put global ntp_server 216.239.35.0' | Out-Null
    $ok = $null
    # Do mais forte para o mais tolerante: usa o primeiro que funcionar nesta rede.
    # Máximo = lista HaGeZi Ultimate (bloqueia também o "Entrar com Facebook").
    foreach ($server in 'x-hagezi-ultimate.freedns.controld.com', 'x-hagezi-proplus.freedns.controld.com', 'dns.adguard-dns.com') {
        # Desliga, grava o servidor e só então liga: uma validação só
        Shell 'settings put global private_dns_mode off' | Out-Null; Start-Sleep -Seconds 3
        Shell "settings put global private_dns_specifier $server" | Out-Null; Start-Sleep -Seconds 2
        Shell 'settings put global private_dns_mode hostname' | Out-Null
        foreach ($n in 1..8) {
            Start-Sleep -Seconds 2
            if ((Shell 'dumpsys connectivity') -match 'ValidatedPrivateDnsAddresses: \[[^\]]+\]') { $ok = $server; break }
        }
        if ($ok) { break }
        Write-Host "O servidor $server não respondeu nesta rede." -ForegroundColor Yellow
    }
    if ($ok) {
        Write-Host "Bloqueio de anúncios ativo ($ok)." -ForegroundColor Green
        Write-Host 'Os anúncios dentro do app do YouTube não são bloqueáveis por DNS (vêm do mesmo servidor dos vídeos).'
    } else {
        # Sem DNS o projetor ficaria sem internet: volta ao DNS da rede
        Shell 'settings delete global private_dns_mode' | Out-Null
        Shell 'settings delete global private_dns_specifier' | Out-Null
        Shell 'settings delete global ntp_server' | Out-Null
        Write-Host 'O DNS privado não funcionou nesta rede (porta 853 bloqueada?). Nada foi mudado.' -ForegroundColor Yellow
    }
}

# Teclado do controle: digitar só com as setas e o OK, com setas para mover o cursor
if ($kbdApk -and (Ask 'Instalar o Teclado do controle (com setas, ç e acentos) e usá-lo como padrão?')) {
    if ((Adb install -r $kbdApk.FullName 2>&1 | Out-String) -match 'Success') {
        Save-Original 'default_input_method' (Shell 'settings get secure default_input_method')
        Shell "ime enable $Kbd/.KeyboardService" | Out-Null
        Shell "ime set $Kbd/.KeyboardService" | Out-Null
        Write-Host 'Teclado do controle ativo.'
    }
}

$disabled = $false
$apps = [ordered]@{
    'com.htc.eventuploadservice'        = 'telemetria da HTC'
    'android.rockchip.update.service'   = 'atualizador do sistema (OTA)'
    'com.htc.htcotaupdate'              = '"Atualização on-line" da HTC (reinicia sozinho)'
    'com.htc.storeos'                   = 'loja/propaganda da HTC'
    'com.htc.htclauncherhighenglishd08' = 'launcher original da HTC (libera ~90 MB de RAM)'
    'com.softwinner.dragonbox'          = 'teste de fábrica da Allwinner'
    'com.softwinner.agingdragonbox'     = 'teste de fábrica da Allwinner (burn-in)'
    'com.softwinner.dragonatt'          = 'teste de fábrica da Allwinner'
    'com.android.printspooler'          = 'serviço de impressão (sobe em todo boot)'
}
$installed = Shell 'pm list packages -e'
foreach ($app in $apps.Keys) {
    if ($installed -notmatch [regex]::Escape("package:$app")) { continue }
    if (Ask "Desativar $($apps[$app]) ($app)?") {
        Save-Original "disabled:$app" 'enabled'
        Shell "pm disable-user --user 0 $app" | Out-Null
        $disabled = $true
    }
}

# Abre o launcher (ele liga o Filtro do controle sozinho com a permissão concedida)
Shell 'input keyevent KEYCODE_HOME' | Out-Null

# Compilar os apps para código nativo: o maior ganho de velocidade, mas demora
if (Ask 'Compilar os apps para código nativo? (bem mais rápido no dia a dia; leva 10 a 15 min)') {
    Save-Original 'compiled' 'yes'
    $skip = 'com.google.android.gms', 'com.android.vending', 'com.android.chrome',
            'com.google.android.youtube.tv', 'com.wbd.stream'
    $packages = @((Shell 'pm list packages -e') -split "`n" | ForEach-Object { $_.Trim() -replace '^package:', '' } |
        Where-Object { $_ -and $skip -notcontains $_ } | Sort-Object)
    $n = 0
    foreach ($p in $packages) {
        $n++
        Write-Host ("[{0}/{1}] {2}: {3}" -f $n, $packages.Count, $p, (Shell "cmd package compile -m speed $p"))
    }
    # Apps grandes: compila guiado pelo uso (perfil), mais leve
    foreach ($p in $skip) { Shell "cmd package compile -m speed-profile $p" | Out-Null }
}

Write-Host "`nPronto!" -ForegroundColor Green
Write-Host 'Recomendado: nas configurações de Projeção do projetor, desligue o keystone automático.'
Write-Host 'Ele é a principal causa dos "pulos" do controle.'
Write-Host 'Segurança: ao terminar, desligue a Depuração (ADB) nas opções do desenvolvedor.'
if (Test-Path $StateFile) { Write-Host "Valores originais anotados em: $StateFile (guarde para o desfazer)" }
if (Ask 'Reiniciar o projetor agora? (necessário para a correção do USB e o Bluetooth)') {
    if ($disabled) {
        # O Android grava os apps desativados com atraso; reiniciar antes perde a mudança
        Write-Host 'Aguardando 15 s para o sistema gravar as mudanças...'
        Start-Sleep -Seconds 15
    }
    Adb reboot
    Write-Host 'Se aparecer a escolha de tela inicial, escolha "Início" e "Sempre".'
}
