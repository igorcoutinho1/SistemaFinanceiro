# Arquitetura e operação

## Componentes

O frontend estático em frontend/ é publicado pela Vercel. A autenticação, as consultas financeiras e as assinaturas Realtime utilizam o Supabase com a chave publicável. As operações privilegiadas usam RPCs com autorização, ou Edge Functions no servidor. A chave de serviço não pertence ao navegador.

## Modelo de acesso

O usuário autenticado possui um vínculo em memberships. A família é identificada por financial_group_id. RLS protege as tabelas financeiras, e funções privilegiadas precisam validar auth.uid e grupo. Administradores e integrantes têm permissões diferentes; o registro de autoria não prova quem pagou a conta. Convites são resgatados por função legada e precisam de auditoria funcional. Comprovantes ficam no bucket privado receipts e são acessados por links assinados temporários.

## Operação e dados

A sincronização usa Realtime e consulta periódica da assinatura das alterações; o histórico de auditoria faz parte desse mecanismo. O Cron gera despesas recorrentes e lembretes, e a Edge Function envia mensagens aos canais ativos. O serviço de e-mail aceitar a mensagem não comprova entrega na caixa de entrada. Os relatórios consideram vencimento e situação atual dos registros, não extratos bancários. A exportação JSON não contém arquivos binários nem autenticação.

## Segurança operacional

Segredos do worker, Telegram e Brevo permanecem no ambiente de servidor/Vault. Rotacione segredos expostos, limite permissões e verifique RLS e RPCs. A PWA não deve armazenar dados financeiros offline. O código usa dependência Supabase JS via CDN; o controle de versão e revisão de dependências ainda merecem acompanhamento.

## Atualizações

Crie branches de desenvolvimento, valide migrações em ambiente de teste, faça backup e confira os checks do GitHub e Vercel. Evite reverter apenas o frontend para versões incompatíveis com as migrações atuais. Preserve backups do Storage e dados financeiros separadamente.
