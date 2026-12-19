# Pendências

> Itens já concluídos ficam em [historico.md](historico.md).
> Este arquivo lista somente o que ainda está em aberto.

## Atalhos, Android 17 e Windows
- [ ] Corrigir extração de datas/horários, seleção de turma/grade e cliques automáticos nos atalhos; testar com DOM semelhante às capturas reais.
- [ ] Acrescentar diagnóstico de espera do JobScheduler, seleção de contato para compartilhamento e continuidade de navegação no Android 17, com fallback nas versões anteriores.
- [ ] Preparar executável Windows com painel local, importação de backup e acesso ao SGE, documentando capacidades e limites.
- [ ] Verificar testes, build Android e build Windows; publicar artefatos somente após validação.

## Ferramentas do dia a dia do professor (aguardando definição)
- [ ] Seletor de ano, atalho turma/data e widget Hoje: aguardam amostra da tela/agenda real do SGE, porque a URL/ano e o dia/horário não estão preservados pelo parser atual.
- [ ] Envio semanal automático de PDF: aguarda destinatário e canal definidos; os relatórios atuais permanecem locais e são compartilhados pela pessoa usuária.

## Publicação e verificação
- [ ] Build e testes finais no GitHub Actions para esta branch de teste.
- [ ] Verificar em GitHub Actions o APK, os testes Android e o EXE.
- [ ] Publicar e conferir os arquivos da release estável.
- [ ] APK assinado 1.8 e publicação após validação.
