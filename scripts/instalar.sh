#!/bin/sh
# Instala o launcher no projetor HY320 pelo ADB por Wi-Fi (Linux/macOS).
# Mesmos passos do instalar.ps1: cada ajuste opcional é perguntado antes e o
# valor original fica anotado em alteracoes.txt para o desfazer.sh.
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
PKG=dev.hy320.launcher
KBD=dev.hy320.keyboard
STATE="$HERE/alteracoes.txt"

if [ -x "$HERE/adb" ]; then ADB="$HERE/adb"; elif command -v adb >/dev/null; then ADB=adb; else
    echo "ADB não encontrado. Instale o Android SDK Platform-Tools:"
    echo "  https://developer.android.com/tools/releases/platform-tools"
    exit 1
fi

ask() { printf '%s [s/N] ' "$1"; read -r a; case "$a" in [sSyY]*) return 0 ;; *) return 1 ;; esac; }
sh_() { "$ADB" -s "$DEV" shell "$@" | tr -d '\r'; }
# Anota o valor original só na primeira vez, para não perder o de fábrica ao rodar de novo
save_original() { grep -q "^$1=" "$STATE" 2>/dev/null || echo "$1=$2" >> "$STATE"; }

# Procura na rede local aparelhos com o ADB ligado (porta 5555). Só a sua rede /24.
find_projector() {
    command -v nc >/dev/null || { echo "(sem o comando nc para procurar; digite o IP)"; return; }
    if command -v ip >/dev/null; then
        PREFIXES=$(ip -4 -o addr show scope global | awk '{print $4}' | cut -d/ -f1 | cut -d. -f1-3 | sort -u)
    else
        PREFIXES=$(ifconfig 2>/dev/null | awk '/inet / && $2 != "127.0.0.1" {print $2}' | cut -d. -f1-3 | sort -u)
    fi
    for p in $PREFIXES; do
        echo "Procurando em $p.1-254 ..."
        i=1
        while [ $i -le 254 ]; do
            (nc -z -w 1 "$p.$i" 5555 >/dev/null 2>&1 && echo "$p.$i" >> "$FOUND") &
            i=$((i + 1))
        done
        wait
    done
}

echo
echo "=== Launcher HY320: instalação ==="
echo "No projetor, a depuração por rede (ADB) precisa estar ligada. Veja o README."
printf 'IP do projetor (Enter para procurar na rede): '; read -r IP
if [ -z "$IP" ]; then
    FOUND=$(mktemp)
    find_projector
    if [ -s "$FOUND" ]; then
        echo "Aparelhos com o ADB ligado:"; cat "$FOUND"
        IP=$(head -1 "$FOUND")
        [ "$(wc -l < "$FOUND")" -gt 1 ] && { printf 'Qual deles? '; read -r IP; }
    fi
    rm -f "$FOUND"
    [ -n "$IP" ] || { echo "Nenhum encontrado. Confira se a depuração está ligada e digite o IP."; exit 1; }
fi
case "$IP" in *:*) DEV=$IP ;; *) DEV=$IP:5555 ;; esac
"$ADB" connect "$DEV"
echo 'Se o projetor perguntar "Permitir depuração", escolha Permitir (marque "Sempre").'
i=0
until [ "$("$ADB" -s "$DEV" get-state 2>/dev/null)" = device ]; do
    i=$((i + 1)); [ $i -ge 30 ] && { echo "Não foi possível conectar em $DEV."; exit 1; }
    sleep 1
done

# Trava de segurança: confere se é mesmo o projetor (chip Allwinner H713, Android 11)
MODEL=$(sh_ getprop ro.product.model)
HW=$(sh_ getprop ro.hardware)
SDK=$(sh_ getprop ro.build.version.sdk)
echo "Conectado: $MODEL (placa $HW, Android API $SDK)"
if [ "$HW" != sun50iw12p1 ] || [ "$SDK" != 30 ]; then
    echo "ATENÇÃO: este aparelho não parece ser o HY320 (esperado: placa sun50iw12p1, Android 11)."
    ask "Continuar mesmo assim?" || exit 1
fi

# 1. Instalar o APK do launcher (o do teclado é instalado mais adiante, se você quiser)
APK=$(ls -t "$HERE"/*.apk 2>/dev/null | grep -viE 'teclado|keyboard' | head -1 || true)
KBD_APK=$(ls -t "$HERE"/*.apk 2>/dev/null | grep -iE 'teclado|keyboard' | head -1 || true)
[ -n "$APK" ] || { echo "Coloque o arquivo .apk do launcher nesta pasta."; exit 1; }
echo; echo "1. Instalando $(basename "$APK")..."
OUT=$("$ADB" -s "$DEV" install -r "$APK" 2>&1 || true)
echo "$OUT"
case "$OUT" in
    *INSTALL_FAILED_UPDATE_INCOMPATIBLE*) echo "Há uma versão com outra assinatura instalada. Rode o desfazer.sh (passo de remover o launcher) e tente de novo."; exit 1 ;;
    *Success*) ;;
    *) exit 1 ;;
esac

# 2. Permissões: ler as imagens próprias e manter o Filtro do controle ligado
echo "2. Concedendo permissões (imagens e Filtro do controle)..."
sh_ pm grant $PKG android.permission.READ_EXTERNAL_STORAGE
sh_ pm grant $PKG android.permission.WRITE_SECURE_SETTINGS

# 3. Tela inicial padrão
echo "3. Definindo como tela inicial..."
CURRENT_HOME=$(sh_ cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN | tail -1)
case "$CURRENT_HOME" in *$PKG*|"") ;; *) save_original home "$CURRENT_HOME" ;; esac
sh_ cmd package set-home-activity $PKG/.MainActivity >/dev/null

echo; echo "--- Ajustes opcionais (recomendados no HY320) ---"
SOUND=$(sh_ settings get system sound_effects_enabled)
if [ "$SOUND" != 0 ] && ask "Desligar o som de clique das teclas? (reduz travadas do controle)"; then
    save_original sound_effects_enabled "$SOUND"
    sh_ settings put system sound_effects_enabled 0
fi
CEC=$(sh_ settings get global hdmi_control_enabled)
if [ "$CEC" != 0 ] && ask "Desligar o HDMI-CEC? (o projetor deixa de consultar o HDMI a cada 30 s)"; then
    save_original hdmi_control_enabled "$CEC"
    sh_ settings put global hdmi_control_enabled 0
fi
USB=$(sh_ getprop persist.sys.usb0device)
if [ "$USB" = 1 ] && ask "Corrigir a porta USB para reconhecer pendrives? (vem de fábrica em modo dispositivo)"; then
    save_original persist.sys.usb0device "$USB"
    sh_ setprop persist.sys.usb0device 0
fi
ANIM=$(sh_ settings get global window_animation_scale)
if [ "$ANIM" != 0.5 ] && ask "Deixar as animações do sistema 2x mais rápidas? (0.5x)"; then
    for key in window_animation_scale transition_animation_scale animator_duration_scale; do
        save_original "$key" "$(sh_ settings get global $key)"
        sh_ settings put global $key 0.5
    done
fi
VERBOSE=$(sh_ settings get global wifi_verbose_logging_enabled)
if [ "$VERBOSE" = 1 ] && ask "Desligar o log detalhado do Wi-Fi? (grava no log a cada 3 s)"; then
    save_original wifi_verbose_logging_enabled "$VERBOSE"
    sh_ cmd wifi set-verbose-logging disabled >/dev/null
fi
BT=$(sh_ settings get global bluetooth_on)
if [ "$BT" != 0 ] && ask "Fazer o Bluetooth iniciar desligado? (economiza ~25 MB; religue nas Configurações quando usar)"; then
    save_original bluetooth_on "$BT"
    sh_ settings put global bluetooth_on 0
fi

# Bloqueio de anúncios pelo DNS privado do Android (não instala nada no projetor)
if ask "Bloquear anúncios e rastreadores em todos os apps? (DNS privado, nível máximo)"; then
    # Do mais forte para o mais tolerante: usa o primeiro que funcionar nesta rede.
    # Máximo = lista HaGeZi Ultimate (bloqueia também o "Entrar com Facebook").
    DNS_LIST="x-hagezi-ultimate.freedns.controld.com x-hagezi-proplus.freedns.controld.com dns.adguard-dns.com"
    save_original private_dns_mode "$(sh_ settings get global private_dns_mode)"
    save_original private_dns_specifier "$(sh_ settings get global private_dns_specifier)"
    save_original ntp_server "$(sh_ settings get global ntp_server)"
    # O DNS privado exige o relógio certo; hora por IP não depende de DNS (time1.google.com)
    sh_ settings put global ntp_server 216.239.35.0
    validated() { sh_ dumpsys connectivity | grep -q 'ValidatedPrivateDnsAddresses: \[[^]]'; }
    OK=
    for server in $DNS_LIST; do
        # Desliga, grava o servidor e só então liga: uma validação só
        sh_ settings put global private_dns_mode off; sleep 3
        sh_ settings put global private_dns_specifier "$server"; sleep 2
        sh_ settings put global private_dns_mode hostname
        n=0; while [ $n -lt 8 ]; do sleep 2; validated && { OK=$server; break; }; n=$((n + 1)); done
        [ -n "$OK" ] && break
        echo "O servidor $server não respondeu nesta rede."
    done
    if [ -n "$OK" ]; then
        echo "Bloqueio de anúncios ativo ($OK)."
        echo "Os anúncios dentro do app do YouTube não são bloqueáveis por DNS (vêm do mesmo servidor dos vídeos)."
    else
        # Sem DNS o projetor ficaria sem internet: volta ao DNS da rede
        sh_ settings delete global private_dns_mode >/dev/null
        sh_ settings delete global private_dns_specifier >/dev/null
        sh_ settings delete global ntp_server >/dev/null
        echo "O DNS privado não funcionou nesta rede (porta 853 bloqueada?). Nada foi mudado."
    fi
fi

# Teclado do controle: digitar só com as setas e o OK, com setas para mover o cursor
if [ -n "$KBD_APK" ] && ask "Instalar o Teclado do controle (com setas, ç e acentos) e usá-lo como padrão?"; then
    if "$ADB" -s "$DEV" install -r "$KBD_APK" | grep -q Success; then
        save_original default_input_method "$(sh_ settings get secure default_input_method)"
        sh_ ime enable $KBD/.KeyboardService >/dev/null
        sh_ ime set $KBD/.KeyboardService >/dev/null
        echo "Teclado do controle ativo."
    fi
fi

DISABLED=
ENABLED_APPS=$(sh_ pm list packages -e)
for entry in \
    "com.htc.eventuploadservice|telemetria da HTC" \
    "android.rockchip.update.service|atualizador do sistema (OTA)" \
    "com.htc.htcotaupdate|\"Atualização on-line\" da HTC (reinicia sozinho)" \
    "com.htc.storeos|loja/propaganda da HTC" \
    "com.htc.htclauncherhighenglishd08|launcher original da HTC (libera ~90 MB de RAM)" \
    "com.softwinner.dragonbox|teste de fábrica da Allwinner" \
    "com.softwinner.agingdragonbox|teste de fábrica da Allwinner (burn-in)" \
    "com.softwinner.dragonatt|teste de fábrica da Allwinner" \
    "com.android.printspooler|serviço de impressão (sobe em todo boot)"; do
    app=${entry%%|*}; label=${entry#*|}
    echo "$ENABLED_APPS" | grep -qx "package:$app" || continue
    if ask "Desativar $label ($app)?"; then
        save_original "disabled:$app" enabled
        sh_ pm disable-user --user 0 "$app"
        DISABLED=1
    fi
done

# Abre o launcher (ele liga o Filtro do controle sozinho com a permissão concedida)
sh_ input keyevent KEYCODE_HOME

# Compilar os apps para código nativo: o maior ganho de velocidade, mas demora
if ask "Compilar os apps para código nativo? (bem mais rápido no dia a dia; leva 10 a 15 min)"; then
    save_original compiled yes
    SKIP="com.google.android.gms com.android.vending com.android.chrome com.google.android.youtube.tv com.wbd.stream"
    PACKAGES=$(sh_ pm list packages -e | sed 's/^package://' | sort)
    TOTAL=$(echo "$PACKAGES" | wc -l | tr -d ' '); n=0
    for p in $PACKAGES; do
        n=$((n + 1))
        case " $SKIP " in *" $p "*) continue ;; esac
        echo "[$n/$TOTAL] $p: $(sh_ cmd package compile -m speed "$p" | tail -1)"
    done
    # Apps grandes: compila guiado pelo uso (perfil), mais leve
    for p in $SKIP; do sh_ cmd package compile -m speed-profile "$p" >/dev/null 2>&1 || true; done
fi

echo; echo "Pronto!"
echo "Recomendado: nas configurações de Projeção do projetor, desligue o keystone automático."
echo 'Ele é a principal causa dos "pulos" do controle.'
echo "Segurança: ao terminar, desligue a Depuração (ADB) nas opções do desenvolvedor."
[ -f "$STATE" ] && echo "Valores originais anotados em: $STATE (guarde para o desfazer)"
if ask "Reiniciar o projetor agora? (necessário para a correção do USB e o Bluetooth)"; then
    if [ -n "$DISABLED" ]; then
        # O Android grava os apps desativados com atraso; reiniciar antes perde a mudança
        echo "Aguardando 15 s para o sistema gravar as mudanças..."
        sleep 15
    fi
    "$ADB" -s "$DEV" reboot
    echo 'Se aparecer a escolha de tela inicial, escolha "Início" e "Sempre".'
fi
