#!/bin/sh
# Desfaz o que o instalar.sh mudou no projetor, perguntando passo a passo.
# Usa os valores originais anotados em alteracoes.txt; sem esse arquivo,
# usa os valores de fábrica conhecidos do HY320.
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
PKG=dev.hy320.launcher
KBD=dev.hy320.keyboard
STATE="$HERE/alteracoes.txt"

if [ -x "$HERE/adb" ]; then ADB="$HERE/adb"; elif command -v adb >/dev/null; then ADB=adb; else
    echo "ADB não encontrado."; exit 1
fi

ask() { printf '%s [s/N] ' "$1"; read -r a; case "$a" in [sSyY]*) return 0 ;; *) return 1 ;; esac; }
sh_() { "$ADB" -s "$DEV" shell "$@" | tr -d '\r'; }
# Volta uma configuração; "null" (não existia) apaga a chave
restore() {
    if [ "$3" = null ] || [ -z "$3" ]; then sh_ settings delete "$1" "$2" >/dev/null
    else sh_ settings put "$1" "$2" "$3"; fi
}

echo
echo "=== Launcher HY320: desfazer ==="
printf 'IP do projetor: '; read -r IP
case "$IP" in *:*) DEV=$IP ;; *) DEV=$IP:5555 ;; esac
"$ADB" connect "$DEV"
[ "$("$ADB" -s "$DEV" get-state 2>/dev/null)" = device ] || { echo "Não foi possível conectar em $DEV."; exit 1; }

# Valores originais (ou os de fábrica do HY320)
value() { [ -f "$STATE" ] && grep "^$1=" "$STATE" | head -1 | cut -d= -f2- || true; }
has() { [ -f "$STATE" ] && grep -q "^$1=" "$STATE"; }
SOUND=1; CEC=1; USB=1
HOME_ACTIVITY=com.htc.htclauncherhighenglishd08/com.htc.activity.HomeActivity
KNOWN='com\.htc\.eventuploadservice|android\.rockchip\.update\.service|com\.htc\.htcotaupdate|com\.htc\.storeos|com\.htc\.htclauncherhighenglishd08|com\.softwinner\.dragonbox|com\.softwinner\.agingdragonbox|com\.softwinner\.dragonatt|com\.android\.printspooler'
if [ -f "$STATE" ]; then
    echo "Usando os valores anotados em $STATE"
    SOUND=$(value sound_effects_enabled); SOUND=${SOUND:-1}
    CEC=$(value hdmi_control_enabled); CEC=${CEC:-1}
    USB=$(value persist.sys.usb0device); USB=${USB:-1}
    H=$(value home); HOME_ACTIVITY=${H:-$HOME_ACTIVITY}
    APPS=$(grep '^disabled:' "$STATE" | cut -d= -f1 | cut -d: -f2)
else
    echo "alteracoes.txt não encontrado: usando os valores de fábrica do HY320."
    APPS=$(sh_ pm list packages -d | sed 's/^package://' | grep -xE "$KNOWN" || true)
fi

for app in $APPS; do
    ask "Reativar $app?" && sh_ pm enable "$app"
done
[ "$(sh_ settings get system sound_effects_enabled)" != "$SOUND" ] && ask "Voltar o som de clique das teclas?" &&
    sh_ settings put system sound_effects_enabled "$SOUND"
[ "$(sh_ settings get global hdmi_control_enabled)" != "$CEC" ] && ask "Religar o HDMI-CEC?" &&
    sh_ settings put global hdmi_control_enabled "$CEC"
[ "$(sh_ getprop persist.sys.usb0device)" != "$USB" ] && ask "Voltar a porta USB ao modo de fábrica? (pendrives deixam de funcionar)" &&
    sh_ setprop persist.sys.usb0device "$USB"
if has window_animation_scale && ask "Voltar a velocidade original das animações?"; then
    for key in window_animation_scale transition_animation_scale animator_duration_scale; do
        restore global $key "$(value $key)"
    done
fi
if has wifi_verbose_logging_enabled && ask "Religar o log detalhado do Wi-Fi?"; then
    sh_ cmd wifi set-verbose-logging enabled >/dev/null
fi
if has bluetooth_on && ask "Fazer o Bluetooth voltar a iniciar ligado?"; then
    restore global bluetooth_on "$(value bluetooth_on)"
fi
if [ "$(sh_ settings get global private_dns_mode)" = hostname ] && ask "Desligar o bloqueio de anúncios (DNS privado)?"; then
    restore global private_dns_mode "$(value private_dns_mode)"
    restore global private_dns_specifier "$(value private_dns_specifier)"
    restore global ntp_server "$(value ntp_server)"
fi
if sh_ pm list packages | grep -qx "package:$KBD" && ask "Remover o Teclado do controle?"; then
    IME=$(value default_input_method)
    [ -n "$IME" ] && [ "$IME" != null ] && sh_ ime set "$IME" >/dev/null
    "$ADB" -s "$DEV" uninstall $KBD
fi
if has compiled && ask "Desfazer a compilação nativa dos apps? (o sistema volta a compilar aos poucos)"; then
    sh_ cmd package compile --reset -a | tail -1
fi
if sh_ pm list packages | grep -qx "package:$PKG" && ask "Remover o launcher e voltar à tela inicial original?"; then
    sh_ cmd package set-home-activity "$HOME_ACTIVITY" >/dev/null
    # Desligar o filtro antes de remover, preservando outros serviços de acessibilidade
    SERVICES=$(sh_ settings get secure enabled_accessibility_services | tr ':' '\n' | grep -v "$PKG" | grep -vx null | paste -sd: - || true)
    if [ -n "$SERVICES" ]; then
        sh_ settings put secure enabled_accessibility_services "$SERVICES"
    else
        sh_ settings delete secure enabled_accessibility_services >/dev/null
        sh_ settings put secure accessibility_enabled 0
    fi
    "$ADB" -s "$DEV" uninstall $PKG
fi

echo; echo "Pronto."
if ask "Reiniciar o projetor agora?"; then
    echo "Aguardando 15 s para o sistema gravar as mudanças..."
    sleep 15
    "$ADB" -s "$DEV" reboot
fi
