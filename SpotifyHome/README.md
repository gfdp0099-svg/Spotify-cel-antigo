# Spotify Home Player (launcher Android)

Launcher real (categoria `HOME`) com interface estilo Spotify para transformar um celular antigo em player dedicado.
Kotlin nativo, Views programáticas, **zero dependências externas** (só SDK Android + stdlib). minSdk 21 (Android 5.0).

## 1. Credenciais do Spotify (uma vez)
1. https://developer.spotify.com/dashboard → *Create app* → marque **Web API**.
2. Em *Redirect URIs* adicione exatamente: `spotifyhome://callback`
3. Copie o **Client ID**. Em *User Management*, adicione o e-mail da conta que vai usar (apps em modo desenvolvimento aceitam poucos usuários e exigem que o dono do app tenha Premium — regra atual da Spotify).
4. Informe o Client ID **no app** (Ajustes → Client ID) ou em `gradle.properties` (`SPOTIFY_CLIENT_ID=...`) antes de compilar.

## 2. Compilar
- **Android Studio**: abra a pasta → *Build > Build APK(s)* (ou `./gradlew assembleRelease` após o Studio gerar o wrapper).
- **Linha de comando** (JDK 17, Android SDK, Gradle 8.7+): `gradle :app:assembleRelease`
- **GitHub Actions** (sem instalar nada): suba a pasta para um repositório; o workflow `.github/workflows/build.yml` gera o APK em *Actions → Artifacts*. Opcional: secret `SPOTIFY_CLIENT_ID`.

APK: `app/build/outputs/apk/release/app-release.apk` (assinado com chave debug, instalável direto).

## Modo direto (Spotify como tela inicial, sem login)
Vem ligado por padrão. Apertar Home ou ligar o celular abre o app do Spotify; **dois Home rápidos** (menos de 1,5 s) ou o botão Voltar a partir do Spotify mostram o launcher (gaveta de apps, ajustes). Dá para desligar em Ajustes. O login com a conta (seções 1 e 2) é opcional e só serve para a Home, a busca e a biblioteca do launcher.

## 3. Configurar no aparelho
Na primeira abertura aparece um **assistente de configuração** com os passos abaixo (também em Ajustes → Assistente de configuração).
1. Instale o APK e abra *Spotify Home* → **Ajustes**.
2. *Salvar e entrar* (login OAuth PKCE no navegador).
3. *Controles de mídia — acesso a notificações* → ative "Spotify Home" (dá a capa, título, barra de progresso e controles do app Spotify; funciona também sem Premium).
4. *Definir como launcher padrão*. Ele permanece como Home após reiniciar.

## O que faz
- **Início**: tocadas recentemente, playlists, álbuns salvos, artistas seguidos, mais ouvidas e artistas favoritos.
- **Buscar** (músicas, artistas, álbuns, playlists) e **Biblioteca** (playlists, álbuns, artistas, recentes).
- **Mini player + player em tela cheia** (play/pause, anterior/próxima, barra de progresso com seek, capa, cor de fundo da capa).
- **Gaveta de apps** (ícone de grade; toque longo = info do app), **notificações** (sino), **ajustes do Android**; botão Home volta à Início.
- **Tela de bloqueio**: usa a notificação de mídia nativa do próprio app Spotify (capa, nome, artista, controles). O launcher não precisa reimplementar isso.

## Limitações oficiais (sem contorno)
- *Tocar* um item escolhido no launcher usa `PUT /me/player/play` → **exige Premium** e um dispositivo Spotify ativo. Sem Premium (ou sem dispositivo), o item é aberto no app do Spotify e o launcher segue controlando pela sessão de mídia.
- Sem a permissão de notificações, o launcher usa `/me/player/currently-playing` a cada 8 s (só com a tela ligada); controles por esse caminho exigem Premium.
- **Recomendações**: o endpoint `/recommendations` foi descontinuado pela Spotify para novos apps; a Home usa "mais ouvidas" e "artistas favoritos" (`/me/top`).
- **App Remote SDK** não incluído (AAR privado, adiciona peso); a sessão de mídia cobre metadados e controles.
- Não há telas de detalhe de álbum/playlist/artista: tocar abre/reproduz o item inteiro.
- O projeto **não foi compilado** no ambiente onde foi gerado (sem Android SDK/rede). Se o primeiro build apontar algum erro, é pontual — mande a mensagem.

## Otimização
Sem libs (sem Compose/AndroidX/Glide/OkHttp), views programáticas (sem inflar XML), R8 + shrinkResources, cache LRU de imagens limitado a ~1/10 do heap + cache em disco (50–80 MB), decodificação reduzida (RGB_565), cache JSON em memória/disco, 1 timer de 1 s apenas com a tela ligada e música tocando, zero serviços próprios além do listener gerenciado pelo sistema.
