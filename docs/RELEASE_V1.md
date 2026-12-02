# Publicação 1.0.0

Versão consolidada com base na RC2 aprovada pelo usuário. O SQL 031 e as configurações anteriores são pré-requisitos. A publicação do frontend não executa migrações nem altera segredos, Cron ou Edge Functions.

## Homologação

- Conferir login, cadastro, redefinição de senha e logout com contas de teste.
- Confirmar que duas famílias independentes não acessam os dados uma da outra por interface, API e RPC, inclusive com IDs conhecidos.
- Validar convite, remoção de membro e permissões de lançamentos.
- Testar upload de comprovante e URL assinada, acesso anônimo negado e bucket privado.
- Testar faturas, recorrências, sincronização, relatórios PDF/CSV, Telegram e e-mail.
- Conferir tema e layout no celular, tablet e computador.
- Conferir respostas 404/403 para arquivos de ambiente e metadados Git; confirmar a raiz de publicação frontend.
- Rotacionar credenciais anteriormente expostas; nunca registrar valores em logs ou commits.
- Revisar definição e privilégios de funções legadas, além da configuração de senha no Supabase Auth.

## Release

A branch main reúne a linha de desenvolvimento aprovada. O workflow de release, limitado à versão 1.0.0, executa a verificação de segredos e publica a tag/release caso ainda não exista. O deploy de produção na Vercel é independente desse workflow.

## Limitações

O usuário informou sucesso na versão candidata, sem evidência individual de todos os testes. Não houve auditoria externa, teste de invasão, execução direta do Supabase ou teste real de recuperação de senha pelo assistente. A versão 1.0.0 é uma consolidação funcional, não uma certificação de segurança. Caso haja falha, preserve o banco e investigue antes de reverter o frontend.
