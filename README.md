# Financeiro PRO

**Web 2.0.1 — ERP financeiro individual e familiar**

Android 2.1.0 (40): release estável publicada, CI aprovado e homologação final 9/9 informada pelo proprietário. Desenvolvimento principal encerrado; regime de manutenção. A ponte 2.1.0-beta (39) permanece disponível para clientes antigos.

Organize receitas, despesas, cartões, metas e compromissos financeiros em um único ambiente compartilhado. O Financeiro PRO é uma aplicação web responsiva em português brasileiro, com acesso por conta individual e permissões por família.

## Funcionalidades

| Área | Recursos |
|---|---|
| Visão geral | Saldos, categorias, despesas pendentes, projeções e alertas |
| Lançamentos | Receitas, despesas, parcelamentos, recorrências, busca e edição |
| Carteiras | Transferências, cartões de múltiplos bancos, fechamento, vencimento, faturas e limites |
| Planejamento | Caixinhas, metas, calendário, análise de gastos e comparativos por autor |
| Relatórios | CSV, PDF mensal/anual e por autor cadastral |
| Família | Convites, permissões, sincronização Realtime e atualização manual |
| Segurança | Auditoria, exportação JSON, RLS e comprovantes privados |
| Notificações | Telegram, e-mail e central interna, conforme preferências |
| Experiência | Tema claro/escuro, login animado e PWA responsiva |

## Arquitetura

```mermaid
flowchart TD
    A[Navegador / PWA] --> B[Vercel - frontend estático]
    A --> C[Supabase Auth / API / Realtime]
    C --> D[(PostgreSQL + RLS)]
    A --> E[Storage privado]
    F[Supabase Cron] --> D
    F --> G[Edge Function notification-worker]
    G --> D
    G --> H[Telegram Bot API]
    G --> I[Brevo API]
```

- Frontend: HTML, CSS e JavaScript ES Modules; build estático validado para a pasta `public`.
- Android: Java nativo, cache local cifrado e fila de operações suportadas; atualização assinada pelo GitHub Releases.
- Backend: Supabase Auth, PostgreSQL, RPCs, Row Level Security, Realtime, Storage, Edge Functions e Cron.
- Hospedagem: Vercel, Root Directory `frontend`, Output Directory `public`, branch de produção `feature/financeiro-unificado`.
- Relatórios PDF e CSV gerados no navegador. PWA exige conexão para acessar dados financeiros.

## Desenvolvimento e implantação

1. Clone o repositório e use um projeto Supabase próprio para desenvolvimento.
2. Configure URL e chave **publishable** em `frontend/js/supabase.js`. Nunca use service_role, chave secreta ou senha de banco no frontend.
3. O projeto evoluiu a partir de um esquema legado já existente. As migrações 015–041 são incrementais; este repositório ainda não oferece um bootstrap completo para um banco vazio. Não execute tudo indiscriminadamente em um ambiente existente.
4. Consulte os guias em `docs/` e `supabase/setup/`. Confirme o bucket privado `receipts`, as políticas, Auth e URLs de redirecionamento para `success.html`.
5. Sirva `frontend/` por HTTP local (por exemplo, `python -m http.server 8000 --directory frontend`) ou configure a Vercel conforme acima.
6. Configure notificações somente no servidor, usando Secrets, Vault e Cron. Não grave credenciais no Git.

## Segurança e privacidade

O identificador do projeto e a chave publicável são visíveis por design. RLS e autorização das RPCs são as barreiras de segurança. O bucket privado usa URLs assinadas de curta duração; arquivos baixados anteriormente não podem ser revogados. O backup JSON não contém os bytes dos comprovantes, credenciais ou contas de autenticação.

A checagem de padrões de segredos roda no GitHub Actions. Ela não substitui auditoria de histórico, dependências, funções privilegiadas ou testes de isolamento em ambiente real. Reporte falhas de forma privada; não publique dados financeiros ou chaves em issues.

## Documentação

- [Encerramento e continuidade](docs/ENCERRAMENTO_PROJETO.md)
- [Pagamento com valor real](docs/PAGAMENTO_VALOR_REAL.md)
- [Manual do usuário](docs/MANUAL_USUARIO.md)
- [Operação, backup e recuperação](docs/OPERACAO_MANUTENCAO.md)
- [Homologação final](docs/HOMOLOGACAO_FINAL.md)
- [Transição estável e continuidade](docs/TRANSICAO_ESTAVEL.md)
- [Arquitetura e operação](docs/ARQUITETURA.md)
- [Histórico de versões](CHANGELOG.md)
- [Homologação e implantação](docs/RELEASE_V1.md)
- [Segurança da autenticação](docs/RC2_SEGURANCA.md)
- [Comprovantes privados](docs/FASE30.md)

O sistema organiza registros informados pelo usuário; não é uma integração bancária nem garante saldos de instituições financeiras.
