# Como instalar

Todos os arquivos ficam na [última versão](https://github.com/nabikendo/sge-diario-widget/releases/latest), na parte **Assets**, no fim da página.

| Sistema | Arquivo | Atualiza sozinho |
|---|---|---|
| Android 8 ou superior | `SGE-Diario-<versão>.apk` (também na Google Play, teste fechado) | Sim |
| Windows (x64) | `SGE-Diario-Desktop-Setup-<versão>.exe` | Sim |
| Mac com chip Apple | `SGE-Diario-Desktop-<versão>-mac-arm64.dmg` | Não |
| Mac Intel | `SGE-Diario-Desktop-<versão>-mac-x64.dmg` | Não |
| Linux: Ubuntu, Mint, Zorin, Debian | `SGE-Diario-Desktop-<versão>-amd64.deb` | Sim |
| Linux: qualquer distribuição | `SGE-Diario-Desktop-<versão>-amd64.AppImage` | Sim |

Pré-versões para teste ficam nos [pré-lançamentos](https://github.com/nabikendo/sge-diario-widget/releases).

## Android

1. Baixe o `.apk` e abra o arquivo. Se o Android pedir, autorize a instalação de apps desta origem.
2. Abra o app, entre no SGE pela aba **SGE Web** e toque em atualizar em **Meu diário** ou **Coordenação**. Se preferir, puxe a tela para baixo.
3. Na Coordenação, toque em **Ler turmas do SGE** para carregar as turmas da escola.

## Windows

1. Baixe o arquivo que começa com `SGE-Diario-Desktop-Setup` e termina em `.exe`.
2. Abra o arquivo baixado (pasta **Downloads**).
3. Se aparecer a tela azul **"O Windows protegeu o computador"**, clique em **Mais informações**:

   ![Tela azul do Windows com o link "Mais informações" destacado](imagens/smartscreen-1-mais-informacoes.png)

4. Clique em **Executar assim mesmo**:

   ![Tela azul com o botão "Executar assim mesmo" destacado](imagens/smartscreen-2-executar-assim-mesmo.png)

   O aviso aparece porque o instalador ainda não tem assinatura digital paga. O código do app está aberto neste repositório.
5. Siga o instalador e abra o **SGE Diário** pela área de trabalho ou pelo menu Iniciar.

O app se atualiza sozinho.

## Mac

1. Baixe o `.dmg` certo para o seu Mac. Para saber qual é, clique na maçã → **Sobre este Mac**:
   - chip Apple (M1, M2, M3, M4): `…-mac-arm64.dmg`
   - Intel: `…-mac-x64.dmg`
2. Abra o `.dmg` e arraste **SGE Diário Desktop** para **Aplicativos**.
3. Na primeira vez, o Mac avisa que não pode verificar o app. Em **Aplicativos**, clique com o botão direito no app → **Abrir** → **Abrir**. Se essa opção não aparecer, vá em **Ajustes do Sistema → Privacidade e Segurança** e clique em **Abrir mesmo assim**.

O Mac não atualiza o app sozinho: para uma versão nova, baixe o `.dmg` de novo e substitua o app em **Aplicativos**.

## Linux

**Ubuntu, Mint, Zorin, Debian e derivados:** baixe o `.deb`, abra com dois cliques e clique em **Instalar**. Pelo terminal:

```bash
sudo apt install ./SGE-Diario-Desktop-<versão>-amd64.deb
```

**Qualquer distribuição:** baixe o `.AppImage`, dê permissão de execução e abra:

```bash
chmod +x SGE-Diario-Desktop-<versão>-amd64.AppImage
./SGE-Diario-Desktop-<versão>-amd64.AppImage
```

Os dois formatos se atualizam sozinhos.

## Depois de instalar

Abra o app e clique em **Entrar no SGE**. O app reconhece sozinho se o perfil é Servidor (professor) ou Unidade escolar (coordenação). Para trocar de perfil, use **Configurações → Conta → Trocar de perfil no SGE**.

Primeira vez no app? Veja os [Primeiros passos](ajuda.md), com as telas e os problemas mais comuns.
