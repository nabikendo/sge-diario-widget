# Versões e publicação

## Versões

Usamos três números no formato **MAIOR.MENOR.CORREÇÃO**. Em **2.5.15**, o **2** identifica a geração do app, o **5** a série de funcionalidades e o **15** a revisão dessa série.

| Próxima versão | Quando usar |
|---|---|
| `2.5.16` | Corrigir falhas mantendo a compatibilidade. |
| `2.6.0` | Adicionar um recurso compatível, como novos filtros no painel. |
| `3.0.0` | Fazer uma mudança que quebra compatibilidade, como trocar o formato de backup sem oferecer migração. |

O fluxo estável usa [release/versao.txt](../release/versao.txt) ou a versão informada no disparo manual para compilar o APK, o EXE, os pacotes .deb e .AppImage do Linux e os .dmg do Mac. O Android também usa um código interno de compilação para ordenar instalações. [Referência do versionamento semântico](https://semver.org/lang/pt-BR/).

## Chave do canal de teste

O **SGE Diário (teste)**, publicado na tag `latest`, usa uma chave própria, separada da chave da versão estável. Ela fica só nos segredos do repositório, em **Settings → Secrets and variables → Actions**:

| Segredo | Conteúdo |
|---|---|
| `TESTE_KEYSTORE_BASE64` | O arquivo da chave (`.p12`) convertido em base64. |
| `TESTE_KEYSTORE_PASSWORD` | A senha escolhida ao criar a chave. |

Crie a chave no seu computador, fora da pasta do projeto. O alias precisa ser `sge-teste`:

```
keytool -genkeypair -storetype PKCS12 -keystore sge-teste.p12 -alias sge-teste -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=SGE Diario Teste"
```

Guarde o arquivo e a senha num lugar seguro e nunca os envie para o repositório. Se a chave se perder, quem usa o app de teste terá de desinstalar e instalar de novo.

Sem os segredos, o build da `main` para com um erro e não publica. Branches e PRs continuam compilando, mas com uma chave temporária: esse APK não atualiza um app de teste já instalado.

## Publicação na Google Play

O workflow **Release estável** gera o APK do GitHub e um AAB assinado para a loja. Ambos usam a mesma versão e o mesmo `versionCode` (número da execução do workflow). O AAB fica no artefato `android-play-estavel`, na execução em **Actions**.

1. No Play Console, cadastre o app `br.to.seduc.sgediariowidget` e configure o Play App Signing. Use como chave de upload a chave que já assina os builds do workflow, ou ajuste a assinatura antes de enviar. Se quiser que a Play atualize instalações do APK do GitHub, confirme que a **chave de assinatura do app** da Play corresponde à do APK já distribuído.
2. Envie o primeiro AAB pelo Play Console e conclua a configuração do app e os testes exigidos. Confirme que o app tem acesso à faixa de produção. Se já houver versões na Play, o próximo número de execução do workflow precisa superar o maior `versionCode` já enviado.
3. No Google Cloud, habilite a **Google Play Android Developer API** e crie uma conta de serviço. No Play Console, conceda a essa conta permissão de publicar em produção para este app. Salve o JSON da conta em **Settings → Secrets and variables → Actions → Secrets** como `PLAY_SERVICE_ACCOUNT_JSON`.
4. Em **Settings → Secrets and variables → Actions → Variables**, defina `PLAY_PUBLICAR_AUTOMATICAMENTE` como `true`. A partir daí, o workflow envia o AAB para a faixa **alpha** (teste fechado) da Play. Com a variável ligada, isso acontece a cada merge na `main` que mude o código Android, mesmo sem mudar `release/versao.txt`. A disponibilidade na loja depende do processamento e da revisão do Google Play.

Se o GitHub Releases já estiver publicado e apenas o envio à Play falhar, corrija a configuração e use **Re-run failed jobs** na mesma execução, enquanto o artefato estiver disponível. Confira no Play Console se o envio anterior chegou antes de tentar novamente.


