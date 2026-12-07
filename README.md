# HY320 Launcher

Tela inicial leve, sem propaganda e com visual de cinema (destaque no topo, fileiras de apps e detalhes em vinho) para o **projetor HY320** (Android TV 11), mais a solução para dois problemas comuns do aparelho: o [**controle remoto pulando/repetindo teclas**](#controle-remoto-do-hy320-pulando-repetindo-ou-travando-veja-a-solução) e o [**pendrive não reconhecido**](#pendrive-não-aparece-no-hy320-usb-não-reconhece).

![Tela inicial com o tema Vinho e a foto no fundo](docs/screenshots/01-inicio.jpg)

> *English summary at the end.*

## Por que existe

A tela inicial original do HY320 ocupa ~96 MB de RAM, num aparelho com menos de 1 GB, e mostra propaganda. Com pouca memória, o sistema trava e "dispara" as setas do controle: o cursor pula vários ícones de uma vez. Este launcher:

- é leve: APK de ~450 KB, sem WebView nem bibliotecas pesadas, e sem desfoque em tempo real (o fundo é desenhado uma vez só);
- tem um **Filtro do controle** que descarta as setas que chegam atrasadas quando o sistema trava;
- traz um script que desliga, só com a sua permissão, o que mais pesa no aparelho (telemetria, propaganda, cliques sonoros, HDMI-CEC), compila os apps para código nativo e bloqueia anúncios em todos os apps;
- corrige a porta USB, que vem de fábrica sem reconhecer pendrives depois do boot.

Tudo funciona **sem root** e pode ser desfeito.

## Controle remoto do HY320 pulando, repetindo ou travando? Veja a solução

**Sintomas:** você aperta a seta uma vez e o cursor anda 3, 5 ou 10 itens. As teclas "travam" e depois disparam todas de uma vez. A lista rola sozinha, o controle parece ter vontade própria. Acontece no menu inicial, nas Configurações (lista de fuso horário), no YouTube etc.

**Não é defeito do controle nem do receptor IR.** Medimos com o ADB: cada toque chega limpo, sem repetição. O problema está no sistema do projetor. Com pouca memória (menos de 1 GB), ele fica ocupado e segura as teclas na fila. Quando libera, entrega tudo junto, e o Android ainda cria repetições falsas porque o "soltar a tecla" chegou atrasado.

O que deixava o sistema ocupado, em ordem de importância:

1. **Keystone automático (correção de trapézio automática).** Mesmo com o projetor parado, ele recalcula o ângulo ~2 vezes por segundo. **Desligue em Configurações → Projeção** (a tela de keystone/trapézio do projetor). Só isso já resolve a maior parte do problema, mesmo sem instalar este launcher.
2. **Som de clique das teclas.** Cada tecla toca um som do sistema. Desligue os sons do sistema nas Configurações, ou pelo ADB: `adb shell settings put system sound_effects_enabled 0`.
3. **HDMI-CEC.** O projetor consulta a porta HDMI a cada 30 s, e cada consulta falha em ~200 ms. Pelo ADB: `adb shell settings put global hdmi_control_enabled 0`.
4. **Launcher original, telemetria e loja da HTC.** Ocupam memória o tempo todo. O instalador deste projeto pode desativá-los (com a sua permissão).

**Resultado medido** (mesmo teste, com o controle de verdade):

| Medida | Antes | Depois |
|---|---|---|
| Setas atrasadas | 36 | **0** |
| Rajadas (disparos) | 2 | **0** |
| Travadas acima de 0,4 s | 1 (até 1,4 s) | **0** |

Como rede de segurança, o **Filtro do controle** deste launcher descarta as setas que chegam atrasadas, em qualquer app.

## Pendrive não aparece no HY320? (USB não reconhece)

Se o pendrive não aparece no gerenciador de arquivos, nem mesmo reiniciando com ele conectado: a porta USB do HY320 vem configurada de fábrica para mudar para "modo dispositivo" ~18 s depois de ligar, e o pendrive desconecta. Formatar em FAT32 ou exFAT não adianta. A correção, sem root, é um comando ADB seguido de reiniciar:

```sh
adb shell setprop persist.sys.usb0device 0
adb reboot
```

Para desfazer: `adb shell setprop persist.sys.usb0device 1`. O instalador oferece essa correção.

## Recursos

| | |
|---|---|
| **Visual de cinema** | Destaque no topo com saudação e o botão "Continuar" (abre o último app), atalhos grandes coloridos e fileiras de apps. O item focado cresce e ganha borda e brilho na cor de destaque. |
| **Detalhes em vinho** | Tema e cor de destaque Vinho por padrão. Há outros 5 temas (Noite estrelada, Aurora, Oceano, Crepúsculo, Floresta, Grafite) e 7 cores de destaque. |
| **Foto no fundo** | A foto "Nós dois" vem no app, misturada ao tema de forma discreta (Discreta, Média ou Forte; vem em Média). Também dá para usar qualquer JPG ou PNG seu: coloque em `Pictures/Wallpapers` ou numa pasta `Wallpapers` no pendrive. |
| **Imagem do projetor** | Brilho, contraste, saturação, matiz e temperatura de cor direto na tela inicial, sem root. |
| **Tecla HDMI** | A tecla do controle sob o símbolo de transmitir (cast) abre a entrada HDMI. |
| **Teclado do controle** | App separado e sem nenhuma permissão: digita só com as setas e o OK, tem setas para mover o cursor, `ç` e uma camada de acentos. |
| **4 tamanhos de ícone** | Grande, Médio, Pequeno e Mínimo (5 a 8 colunas). |
| **Continuar e Favoritos** | Fileira "Continuar de onde parou" (ligada) e de favoritos (opcional). |
| **Organização** | Segure **OK** num app (ou aperte **Menu**) para favoritar, mover, ocultar ou ver as informações. |
| **Atalhos** | Configurações, Wi-Fi, Bluetooth, Entradas (HDMI), Imagem e Personalizar. |

| Apps | Personalizar |
|---|---|
| ![Fileiras e grade de apps](docs/screenshots/02-apps.jpg) | ![Menu Personalizar](docs/screenshots/03-personalizar.jpg) |

> As capturas foram geradas no computador, sem o projetor, com apps de exemplo (os logos são desenhados a partir das marcas oficiais; no projetor aparecem os banners reais de cada app).

## Instalação

Você vai precisar de um computador na mesma rede Wi-Fi do projetor.

### 1. Ligue a depuração por rede (ADB) no projetor

1. Abra **Configurações → Preferências do dispositivo → Sobre** e clique **7 vezes** em **Build** até aparecer "Você agora é um desenvolvedor".
2. Volte e abra **Opções do desenvolvedor**. Ligue a **Depuração USB** (ou **Depuração por rede/ADB**).
3. Anote o **IP** do projetor: **Configurações → Rede e Internet → (sua rede)**.

> Os nomes dos menus podem variar um pouco entre versões do firmware.

### 2. Baixe os arquivos

Na página [**Releases**](../../releases/latest), baixe o `hy320-launcher-instalador-*.zip` e descompacte numa pasta. Ele traz o APK do launcher e o do teclado (`hy320-teclado-*.apk`).

Também é preciso o **ADB**: baixe o [SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools) e coloque o `adb.exe` (com os arquivos `AdbWinApi.dll` e `AdbWinUsbApi.dll`) na mesma pasta.

### 3. Rode o instalador

- **Windows:** clique duas vezes em `instalar.bat`.
- **Linux/macOS:** `sh instalar.sh`

O instalador pede o IP do projetor (ou aperte Enter para ele procurar na rede), confere se o aparelho é mesmo o HY320, instala o launcher, concede as permissões e o define como tela inicial. Depois, **pergunta um por um** os ajustes opcionais. Todos vêm desligados até você responder `s`. Os valores originais ficam anotados em `alteracoes.txt`; guarde esse arquivo para poder desfazer.

Na primeira conexão, o projetor pergunta "Permitir depuração?": escolha **Permitir** e marque **Sempre**.

### 4. Desligue o keystone automático (recomendado)

Esta é a dica mais importante: nas configurações de **Projeção** do projetor, desligue a **correção automática de trapézio (keystone)**. Mesmo com o projetor parado, ela gera 2 eventos por segundo que competem com as teclas do controle. Foi a principal causa dos "pulos" do cursor nos testes. O script não consegue mudar isso; é preciso fazer pelo menu.

## O que o instalador muda

| Ajuste | Por quê | Obrigatório |
|---|---|---|
| Instala `dev.hy320.launcher` e o define como tela inicial | É o launcher | Sim |
| Permissão de ler imagens | Para usar suas imagens como fundo | Sim |
| Permissão `WRITE_SECURE_SETTINGS` | O app de Configurações da HTC desliga os serviços de acessibilidade ao abrir Data/hora e Idioma; o launcher religa o Filtro do controle sozinho. Escreve só as duas chaves de acessibilidade. | Sim |
| Desliga o som de clique (`sound_effects_enabled`) | Cada clique carrega o sistema e atrasa as teclas | Não |
| Desliga o HDMI-CEC (`hdmi_control_enabled`) | O projetor consulta o HDMI a cada 30 s, e cada consulta falha em ~200 ms | Não |
| Animações do sistema em 0.5x | As telas trocam na metade do tempo | Não |
| Desliga o log detalhado do Wi-Fi | Ele grava no log a cada 3 s | Não |
| Bluetooth inicia desligado | Economiza ~25 MB de RAM; religue nas Configurações quando usar | Não |
| Bloqueio de anúncios (DNS privado, nível máximo) | Bloqueia redes de anúncio e rastreadores em todos os apps, inclusive dentro deles, sem instalar nada. Tenta a lista HaGeZi Ultimate (Control D), depois a Pro++ e o AdGuard DNS; se nenhum funcionar na sua rede, desfaz sozinho | Não |
| Teclado do controle como padrão | Digitar com o controle | Não |
| Compila os apps para código nativo (`cmd package compile -m speed`) | O maior ganho de velocidade: de fábrica quase tudo roda interpretado. Leva 10 a 15 min | Não |
| `persist.sys.usb0device` de `1` para `0` | De fábrica, ~18 s após ligar, a porta USB muda para "modo dispositivo" e o pendrive desconecta. Com `0`, ela fica em modo host e os pendrives funcionam. | Não |
| Desativa `com.htc.eventuploadservice` | Telemetria | Não |
| Desativa `android.rockchip.update.service` e `com.htc.htcotaupdate` | Atualizadores do sistema. Uma atualização pode desfazer tudo e reinicia o aparelho sozinha. | Não |
| Desativa `com.htc.storeos` | Loja e propaganda | Não |
| Desativa `com.htc.htclauncherhighenglishd08` | Launcher original (~90 MB de RAM) | Não |
| Desativa testes de fábrica da Allwinner e o serviço de impressão, se existirem | Sobem em todo boot e não servem num projetor | Não |

**Sobre os anúncios:** o bloqueio por DNS pega as redes de anúncio usadas pelos apps (Unity Ads, AppLovin, Google Ads em apps, pop-ups de sites etc.). Os anúncios **do app do YouTube** e os intervalos dos planos de streaming com anúncios não podem ser bloqueados assim: eles vêm do mesmo servidor do vídeo. Para o YouTube, a alternativa é um app de YouTube alternativo sem anúncios (como o SmartTube), por sua conta e risco, já que não está na Play Store e contraria os termos do YouTube.

**Nunca desative** o `com.htc.closedialog`: ele cuida de temperatura, foco e controle remoto.

## Como desfazer

Rode `desfazer.bat` (Windows) ou `sh desfazer.sh`, na mesma pasta onde está o `alteracoes.txt`. Ele pergunta passo a passo: reativar os apps, religar som e HDMI-CEC, voltar a porta USB, as animações, o log do Wi-Fi, o Bluetooth e o DNS, remover o teclado, desfazer a compilação e remover o launcher, voltando à tela inicial original. Sem o `alteracoes.txt`, ele usa os valores de fábrica do HY320.

Manualmente, pelo ADB:

```sh
adb shell pm enable <pacote>                         # reativa um app
adb shell settings put system sound_effects_enabled 1
adb shell settings put global hdmi_control_enabled 1
adb shell setprop persist.sys.usb0device 1
adb shell cmd package set-home-activity com.htc.htclauncherhighenglishd08/com.htc.activity.HomeActivity
adb uninstall dev.hy320.launcher
```

## Uso

- **Setas e OK**: navegar e abrir.
- **Segurar OK** ou **Menu** num app: favoritar, mover, ocultar e ver as informações.
- **Personalizar** (botão no destaque ou atalho grande): tema, fundo e força da foto, cor de destaque, animações, tamanho dos ícones, fileiras, Filtro do controle, imagem do projetor e apps ocultos.
- **Imagem**: brilho, contraste, saturação, matiz e temperatura de cor; vale na hora.
- **Tecla cast** do controle: abre a entrada HDMI.
- **Teclado do controle**: setas andam pelas teclas, OK digita; `←`/`→` no teclado movem o cursor do texto; `?123` e `áé` trocam de camada.
- **Imagens próprias**: copie JPG/PNG para `Pictures/Wallpapers` no projetor, ou crie uma pasta `Wallpapers` na raiz de um pendrive. Ao conectar, as imagens novas são copiadas e aparecem na lista. Imagens com o mesmo nome nunca são sobrescritas.

## Observações técnicas

Coisas descobertas durante o desenvolvimento que podem ajudar outros donos do HY320 (Allwinner H713, `sun50iw12p1`, Android 11, 32-bit):

- **Pendrive não reconhecido:** `persist.sys.usb0device=1` faz o `init` (`/vendor/etc/init/hw/init.sun50iw12p1.usb.rc`) colocar a porta OTG `usbc0` em modo dispositivo depois do boot. O pendrive é detectado e cai em seguida. `setprop persist.sys.usb0device 0` resolve sem root.
- **Cursor pulando:** o controle e o receptor IR estão limpos (todo DOWN tem UP em menos de 300 ms). O atraso nasce no `system_server`, quando ele está ocupado com o keystone automático, os sons de clique e o polling do HDMI-CEC. Quando a fila é liberada, o Android gera repetições falsas.
- **Pasta do pendrive vazia para apps:** no Android 11, listar a pasta do pendrive pelo caminho retorna 0 arquivos para apps. O launcher usa o `MediaStore` do volume.
- **`pm disable-user` seguido de reboot imediato perde a mudança:** espere ~15 s antes de reiniciar.
- **Fundo desenhado uma vez:** tema, estrelas, arco de luz e foto são compostos numa só imagem do tamanho da tela, que a janela exibe. A interface usa só cores e degradês, leves para a GPU do projetor.
- **Ajustes de imagem sem root:** o serviço `vendor.aw.homlet.tvsystem.tvserver@1.0::ITvServer` aceita chamadas de apps comuns (97 grava, 98 lê). Descoberto pelo projeto [ReHY320](https://github.com/raffaeledf9/ReHY320).

## Compilar

Requisitos: JDK 17 e Android SDK (platform 34, build-tools 34).

```sh
./gradlew assembleRelease
# app/build/outputs/apk/release/app-release.apk           (launcher)
# keyboard/build/outputs/apk/release/keyboard-release.apk (teclado)
```

Para o instalador, coloque os dois na pasta `scripts/`; o do teclado precisa ter `teclado` ou `keyboard` no nome.

### Testes

```sh
./gradlew :app:testDebugUnitTest
```

Rodam no computador, sem o projetor (Robolectric), numa tela de 1920x1080: abrir um app pelo OK, botão "Continuar", data em português, apps ocultos, menus (inclusive a volta do foco ao fechar), foco que não pula quando um app é instalado, teclas atrasadas descartadas, todos os temas e a foto do fundo. Com `SCREENSHOTS=1`, gravam as capturas em `app/build/screenshots/`. O GitHub roda os testes, os APKs e o lint a cada push.

Sem um `keystore.properties` na raiz, a release é assinada com a sua chave de debug. Para usar uma chave própria, crie o arquivo:

```properties
storeFile=C:/caminho/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Um APK assinado com outra chave não instala por cima do oficial: desinstale antes.

## Aviso

Projeto independente, sem relação com a HTC ou com o fabricante do projetor. Testado num HY320 com firmware `ADT-3 ... eng.projector.20241225`. Use por sua conta e risco. Tudo é reversível, mas uma atualização do sistema pode desfazer os ajustes.

## Licença e créditos

[MIT](LICENSE). Criado por **Claudio Segura Psicologia e Tecnologia Ltda**, feito com Claude Opus 5.5.

Créditos: o teclado, os ajustes de imagem e a tecla HDMI vêm do projeto [ReHY320](https://github.com/raffaeledf9/ReHY320) (MIT; veja `keyboard/NOTICE.md`). A compilação nativa, as animações, o log do Wi-Fi e o bloqueio de anúncios por DNS seguem o [otimizador do HY320 Mini](https://github.com/cavaleiro-ai/projetor-hy320-mini-otimizador), adaptados a este modelo.

Se você usa o Claude Code, abra esta pasta e peça "instale o launcher no meu projetor": a skill `instalar-launcher` conduz a instalação passo a passo.

---

## English summary

A lightweight, ad-free, cinema-style home screen for the **HY320 projector** (Android TV 11, Allwinner H713). It is small (~320 KB APK) and lets you disable the stock launcher (~96 MB of RAM). Features: 5 color themes, your own wallpapers (auto-imported from a `Wallpapers` folder on a USB drive), 4 icon sizes, and a remote-control filter that drops late D-pad presses.

The installer (`instalar.bat` / `instalar.sh`, needs ADB over Wi-Fi, no root) asks before every optional tweak: disabling telemetry, OTA and ads, turning off click sounds and HDMI-CEC, and `setprop persist.sys.usb0device 0`. That last one is the fix for USB drives disconnecting ~18 s after boot. Everything can be undone with `desfazer.bat` / `desfazer.sh`. Also turn off auto-keystone in the projector's Projection settings: it is the main cause of the cursor "jumping". UI is in Portuguese.

**HY320 remote control jumping, lagging or repeating keys?** It is not the remote: the system stalls (low RAM) and releases queued key presses in a burst. Turn off **auto-keystone** (Projection settings), then system click sounds (`settings put system sound_effects_enabled 0`) and HDMI-CEC (`settings put global hdmi_control_enabled 0`). In our measurements this took late key presses from 36 to 0.

**HY320 USB drive not detected?** Run `adb shell setprop persist.sys.usb0device 0` and reboot. The factory setting switches the USB port to device mode ~18 s after boot.
