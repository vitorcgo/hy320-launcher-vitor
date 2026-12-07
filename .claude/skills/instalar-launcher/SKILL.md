---
name: instalar-launcher
description: Guia uma pessoa leiga, passo a passo, a instalar o Launcher HY320 (e os ajustes opcionais) no projetor HY320 pelo ADB por Wi-Fi, e também a desfazer. Use quando pedirem para instalar, configurar, atualizar ou remover o launcher, o teclado do controle ou as otimizações do projetor.
---

# Instalar o Launcher HY320 com a pessoa

Você conduz alguém que provavelmente nunca usou ADB. Faça no computador tudo
o que der; peça à pessoa só o que é físico (apertar botões no controle,
aceitar avisos na tela do projetor). Uma instrução por vez, em português
simples, e espere a confirmação antes de seguir.

## Regras

- Só mudanças reversíveis. Nada de root, firmware, `adb root` ou partições.
- Antes de qualquer mudança, confira o aparelho: `getprop ro.hardware` deve ser
  `sun50iw12p1` e `getprop ro.build.version.sdk` deve ser `30`. Se não for,
  pare e explique.
- Todo valor original vai para `scripts/alteracoes.txt` antes de ser mudado
  (formato `chave=valor`, igual aos scripts). Sem ele o desfazer usa os valores
  de fábrica.
- Nunca desative `com.htc.closedialog` (temperatura, foco e controle remoto).
- Pergunte cada ajuste opcional. Explique o ganho e a contrapartida em uma
  frase.
- No fim, lembre de desligar a Depuração (ADB): enquanto ligada, qualquer
  aparelho da rede pode se conectar na porta 5555.

## Roteiro

1. **ADB no computador.** Verifique `adb version`. Se faltar: Windows,
   `winget install Google.PlatformTools`; macOS, `brew install android-platform-tools`;
   Linux, o pacote `adb` da distribuição.
2. **APKs.** Se não houver `.apk` em `scripts/`, compile:
   `./gradlew assembleRelease` e copie
   `app/build/outputs/apk/release/app-release.apk` como `scripts/hy320-launcher.apk`
   e `keyboard/build/outputs/apk/release/keyboard-release.apk` como
   `scripts/hy320-teclado.apk`. Precisa de JDK 17 e Android SDK 34; se faltar,
   use os APKs da página Releases do repositório.
3. **Depuração no projetor** (a pessoa faz, com o controle):
   Configurações → Preferências do dispositivo → Sobre → clicar 7 vezes em
   **Build**; voltar, abrir **Opções do desenvolvedor** e ligar a
   **Depuração USB**/**Depuração por rede**.
4. **Achar o projetor.** Peça o IP (Configurações → Rede e Internet → rede
   conectada) ou procure: rode o instalador e aperte Enter no IP, ou varra a
   porta 5555 da rede /24. Conecte com `adb connect IP:5555`; a pessoa aceita
   "Permitir depuração" marcando **Sempre**.
5. **Instalar.** O caminho mais simples é rodar o instalador e responder às
   perguntas junto com a pessoa:
   - Windows: `scripts\instalar.bat`
   - Linux/macOS: `sh scripts/instalar.sh`

   Se preferir rodar os comandos um a um, siga a mesma ordem do
   `scripts/instalar.sh`: instalar o APK, `pm grant` das duas permissões,
   `cmd package set-home-activity dev.hy320.launcher/.MainActivity`, ajustes
   opcionais, teclado, desativar apps, compilar.
6. **Recomendação que o script não faz:** nas configurações de **Projeção** do
   projetor, desligar o **keystone automático**. É a principal causa dos pulos
   do cursor.
7. **Conferir.** `adb shell cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN`
   deve terminar em `dev.hy320.launcher/.MainActivity`, e
   `adb shell settings get secure enabled_accessibility_services` deve conter
   `dev.hy320.launcher/.KeyFilterService` (o launcher liga sozinho ao abrir).
8. **Reiniciar** se a pessoa mudou a porta USB ou o Bluetooth. Depois de
   desativar apps, espere 15 s antes do reboot (senão o Android perde a mudança).

## Ajustes opcionais (o que dizer)

| Ajuste | Ganho | Contrapartida |
|---|---|---|
| Som de clique | menos travadas do controle | sem som ao navegar |
| HDMI-CEC | sem consulta ao HDMI a cada 30 s | o projetor não liga/desliga junto com a TV box |
| Porta USB (`persist.sys.usb0device 0`) | pendrives funcionam | precisa reiniciar |
| Animações 0.5x | telas trocam mais rápido | — |
| Log do Wi-Fi | menos escrita a cada 3 s | — |
| Bluetooth inicia desligado | ~25 MB de memória | religar nas Configurações ao usar |
| Bloqueio de anúncios (DNS privado, nível máximo) | anúncios e rastreadores de todos os apps, inclusive dentro deles (redes de anúncio) | não pega os do app do YouTube (vêm do mesmo servidor dos vídeos); pode quebrar o "Entrar com Facebook"; as consultas de DNS vão para o Control D/AdGuard |
| Teclado do controle | digitar só com as setas, com ç e acentos | — |
| Desativar apps do fabricante | memória e menos coisas em segundo plano | sem atualizações do fabricante |
| Compilar apps | apps mais rápidos | 10 a 15 min com o projetor lento |

## Desfazer

Rode `scripts\desfazer.bat` ou `sh scripts/desfazer.sh` na pasta onde está o
`alteracoes.txt`. Ele pergunta passo a passo e volta os valores anotados.
