# Financeiro PRO — Operação, backup e recuperação
## Inventário operacional
Repositório igorcoutinho1/SistemaFinanceiro; branch de desenvolvimento e produção web feature/financeiro-unificado; main é histórico 1.0.0, não origem atual do Vercel. Vercel sistema-financeiro, Root Directory frontend, Output Directory public, framework Other. Build node scripts/validate-web.mjs && node scripts/build-static.mjs. Site /version.json sem cache. Supabase existente com Auth/Postgres/RLS/Realtime, Storage receipts privado, RPCs, Edge Function notification-worker e cron conforme setup existente; não executar migrações 015–041 indiscriminadamente. Não há bootstrap completo para banco vazio.
Android pacote br.com.financeiropro.app.nativebeta, assinatura PKCS12 permanente, min SDK 26. GitHub Actions Android Beta - APK e Verificar arquivos sensíveis; não criar workflows adicionais. Notificações e download via JobScheduler, sem Firebase.
## Rotina de backup
- Antes de qualquer mudança de banco e regularmente (sugestão semanal): na web, administração > Exportar backup JSON, confirmar e salvar cópia cifrada fora do dispositivo. O arquivo contém dados financeiros e não deve ser publicado.
- Backup JSON é exportação lógica de família, não recuperação integral do projeto. Não inclui contas Auth, credenciais ou bytes dos comprovantes; não há importador universal comprovado.
- No painel Supabase, verificar quais backups/restauração estão disponíveis no plano contratado. Guardar backup PostgreSQL compatível com o projeto, incluindo esquema, funções e políticas, por procedimento oficial do provedor; exportar bytes do bucket privado receipts separadamente com acesso administrativo autorizado. Registrar data, contagens e verificações de integridade. Não publicar dumps no Git.
- Manter cópia offline protegida do keystore e credenciais, e inventário de configurações Vercel/Supabase, secrets, cron e URLs de redirecionamento. Não registrar valores de secrets neste arquivo. Não gerar outra chave para uma instalação existente.
- Testar restauração em ambiente separado com dados fictícios ou cópia protegida e autorizada. Definir periodicidade e retenção conforme necessidade real; não presumir backups automáticos disponíveis.
## Recuperação de incidente
1. Registrar versão, horário, commit, sintomas e escopo. Nunca enviar token, senha ou dados financeiros em issue pública.
2. Web: verificar /version.json, build e logs no Vercel. Se regressão crítica, restaurar deploy conhecido e revisar compatibilidade do banco; rollback pode suspender autoatribuição de domínio, restabelecer promoção após correção.
3. Android: preservar sessão/cache/fila, confirmar canal oficial, pacote e SHA-256. Não desinstalar nem tentar instalar versãoCode menor. Para corrigir regressão, gerar APK de correção com code maior, mesmo certificado e pacote, e repetir CI e homologação.
4. Banco/Storage: interromper escritas se houver risco de perda; preservar evidências, exportar estado atual, recuperar em ambiente separado e validar integridade e isolamento antes de substituir produção. Restaurar objetos privados separadamente, sem tornar bucket público. Não rodar SQL destrutivo sem backup, plano e autorização.
5. Credencial exposta: revogar/rotacionar no provedor e atualizar secrets pertinentes; verificar notificações, logs e acessos. Não presumir que verificação estática cobre histórico ou funções legadas.
## Manutenção
Web: incrementar VERSION, frontend/version.json, título/indicador, CI e testes de versão juntos; build Vercel gera public somente com arquivos permitidos. Android: incrementar versionCode, preservar assinatura/pacote, atualizar baseline oficial, smoke test, nomes de artefatos e gate de publicação do workflow existente. Não sobrescrever releases nem avançar manifesto antes de confirmar arquivos. Testar em aparelho real com contas de teste; atualizar documentação. Após publicação, verificar domínio, canal, logs e comportamento.
## Limitações
Não foi realizada restauração efetiva, auditoria externa ou inspeção administrativa do ambiente Supabase/Vercel nesta fase. O aceite funcional é informado pelo usuário; confirmar backups reais, recuperação, configurações do provedor e RLS separadamente. Sem garantia de execução periódica exata no Android.

## Canal estável
Clientes até code38 precisam atualizar para a ponte code39 antes de obter stable 40. android-beta.json deve continuar em 39. Releases estáveis subsequentes usam tag histórica android-beta-N, release regular e android-stable.json. Antes de nova compilação Android atualizar baseline para o stable anterior e conferir a assinatura; não reutilizar o gate específico de publicação 40. Para falha na publicação após criar release, verificar bytes públicos e manifesto antes de retomar, sem sobrescrever a release.

## Aceite de recuperação
Em 09/12/2026 o proprietário informou aprovação da exportação do backup e recuperação em ambiente de teste. Não foram inspecionados arquivos de backup ou logs de restauração pelo assistente; manter rotina regular, verificar abrangência e testar novamente quando necessário. A versão estável 40 foi publicada; não é necessário novo SQL para o encerramento.
