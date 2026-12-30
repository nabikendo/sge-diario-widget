SGE Diário 2.27.0

### Android
- **Dados de alunos cifrados no aparelho:** turmas, chamadas offline e consistência de frequência agora ficam cifrados em repouso (AES-256-GCM com chave do Android Keystore). A migração dos dados antigos é automática e confere a volta antes de gravar; se algo falhar, o dado original fica intacto e o app avisa.
- **Arquivo de turmas cifrado:** exportação `.sge-turmas` protegida por senha para levar turmas ao Atlas/EducLib sem CSV aberto. O CSV continua disponível, com aviso.
- **Widgets respeitam a privacidade:** o modo privacidade e "ocultar nomes" valem também nos widgets, mostrando iniciais.
- **Ponte com o ecossistema:** outros apps da casa podem ler só título e contagens (sem nome de aluno), com permissão de assinatura; atalhos `sge-diario://` abrem diário, lançar aula, chamada e coordenação (esta atrás da biometria). A sessão do SGE continua sem sair do aparelho.
- **Padronização:** taxa de atualização 90/120 Hz (economia força 60 Hz), tema AMOLED, Agradecimentos e Sobre com licenças, novidades ao atualizar, backup levando as configurações, diagnóstico sem dado de aluno, permissões explicadas, busca global, feedback pelo app, compartilhar com QR/link, sons e vibração configuráveis e página de privacidade. Idiomas parcial: seletor português/inglês e widgets em inglês; as telas principais continuam em português.
- **Limpeza interna:** tela do diário reorganizada, envelope comum de backup Android/desktop e documentação corrigida (backup não contém dados de estudantes).

### Desktop
- Envelope comum de backup e documentação corrigida. Sem mudança de comportamento.

**Ainda sem teste em celular de verdade.** A migração da cifra dos dados de alunos foi testada em testes automáticos, mas ainda não num aparelho real com dados antigos — se o app avisar problema ao abrir, use "Apagar dados locais" e sincronize de novo. Nos testes automáticos, o emulador do Android 17 continua instável e não bloqueia a versão.
