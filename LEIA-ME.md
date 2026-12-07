# Painel Hilux (versão 0.1)

Launcher leve para a multimídia Android da Hilux. Grátis, sem anúncios.

## Como gerar o APK (Android Studio no PC)

1. Instale o Android Studio (developer.android.com/studio).
2. Abra o Android Studio e escolha **Open**. Selecione a pasta `PainelHilux`.
3. Espere a sincronização terminar (precisa de internet; na primeira vez baixa tudo).
   Se pedir para instalar o SDK 34, aceite.
4. Menu **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
5. Quando terminar, clique em **locate** na mensagem do canto inferior.
   O arquivo é `app-debug.apk`.
6. Copie o APK para um pendrive, instale na multimídia (como você já fez com outros APKs).
7. Aperte o botão **Home**. Escolha **Painel Hilux** e marque **Sempre**.

Para voltar ao launcher antigo: Ajustes do Android > Apps > Apps padrão > App inicial.

## O que a versão 0.1 faz

- Tela inicial no visual aprovado: Hilux no centro, chave Multimídia | CarPlay, botões
  laterais (Internet, Som, Microfone) e três cartões (Mapa, Música, Apps).
- Deslizar para a esquerda abre a tela com todos os apps instalados e as configurações.
  Deslizar para a direita volta.
- CarPlay: abre o ZLink. Os apps (ZLink, Radio, Car Settings, DspSetting, Original Car...)
  são achados pelo nome que aparece na tela, então não depende do nome interno.
- A barra do Android e o painel que desce continuam os do sistema.
- Música: botões anterior, play/pause e próxima controlam o player do iPhone.

## O que ainda NÃO está nesta versão

- Hilux 3D girando: por enquanto aparece um desenho simples. Para ativar, coloque imagens
  numeradas em `app/src/main/assets/truck/` (frame_00.webp, frame_01.webp...), de preferência
  36 imagens de uns 640 pixels de largura. O app já está preparado para usá-las.
- Alerta de temperatura e bateria (precisa do adaptador OBD-II USB).
- Rádio com busca automática (precisa testar se o app de Rádio aceita comandos de fora).
- Botões que ligam e desligam Wi-Fi, hotspot e Bluetooth sozinhos: por enquanto abrem a tela
  de ajustes certa. O automático exige permissão especial.
- Mapa dentro do painel: o cartão do mapa é um desenho; ao tocar, abre o Google Maps.

## Se der erro ao compilar

Copie a mensagem de erro (aba **Build** embaixo) e me envie. Esta versão foi escrita sem
poder compilar aqui, então pode precisar de pequenos acertos.

## Botão de internet automático (Shizuku)
1. Na multimídia, instale o app **Shizuku** (APK do site oficial shizuku.rikka.app ou GitHub RikkaApps/Shizuku).
2. Configurações > Sistema > Opções do desenvolvedor > ligue **Depuração sem fio** (ou USB) e abra o Shizuku > "Iniciar via depuração sem fio" (siga as telas do app).
3. No Painel, toque em **Internet** e autorize o Painel no Shizuku.
4. No iPhone: Ajustes > Ponto de Acesso Pessoal > ligue **Maximizar Compatibilidade**. Na multimídia, conecte uma vez na rede do iPhone e salve.
Obs.: o Shizuku precisa ser iniciado de novo a cada vez que a multimídia reinicia (a menos que ela permita iniciar sozinho).

## Gerar o APK pelo GitHub (sem Android Studio)
1. Crie um repositório privado no GitHub e envie estes arquivos (inclusive a pasta .github).
2. Aba Actions > "Gerar APK" > Run workflow (ou ele roda sozinho a cada envio).
3. Quando terminar (uns 5 min), abra a execução e baixe "PainelHilux-apk" em Artifacts. Dentro do zip está o app-debug.apk.

## Versoes
Cada envio ao GitHub gera uma Release com o APK assinado pela chave fixa. O botao Atualizar versao do painel baixa dali.
