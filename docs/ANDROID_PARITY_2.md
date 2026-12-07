# Financeiro PRO — matriz de paridade e aceite 2.0.0-beta

Base revisada: 1.9.7, commit 7dd4f0ab3ab328979944f0cf3825b43ceb5b4bc8. Revisão estática dos módulos, funções de banco e fluxos críticos; não é auditoria de segurança independente nem comprovação de todas as regras em produção.

| Área | Android | Diferenças/limites a validar |
|---|---|---|
| Conta e família | login, recuperação, vínculo, identificação | cadastro, entrada por convite e inicialização de família pela web |
| Lançamentos | receitas/despesas, edição/exclusão e fila nos fluxos suportados | histórico completo é consulta; edição histórica pelos fluxos disponíveis ou web |
| Carteiras | saldos e transferências | comparar saldo anterior, acumulado e reversões |
| Cartões | cadastro, faturas, parcelamento, pagamento | comparar limites e ciclo de fechamento com card-limits.js; testar ajustes e múltiplos cartões |
| Caixinhas | metas e movimentações | conferir saldo, permissões e concorrência |
| Recorrências | cadastro, edição, pausa, retomada, encerramento | agenda existente não é editável; geração no servidor; testar 45 dias e baixa automática |
| Calendário | meses e filtros | cache limitado a períodos consultados |
| Inteligência | planejamento, orçamento, evolução, projeções | comparar valores e janelas de cálculo; não confundir resultado com patrimônio |
| Histórico | phase16_search, 50 por página | consulta offline da última página; filtros de texto/valor, tipo e status |
| Relatórios | PDF/CSV, mês/ano/personalizado, autor | até um ano/5000 linhas; PDF textual paginado, sem todos os gráficos/formatos da web; geração online |
| Notificações | preferências, lembretes nativos, central e leitura | e-mail/Telegram configurados na web; JobScheduler sujeito ao Android; sem push instantâneo |
| Comprovantes | consulta e associação em liquidados elegíveis | visualizador externo, até 10 MB; pagamento avulso com comprovante deve ser comparado à phase29_pay_expense; objetos antigos/órfãos não são apagados |
| Administração | integrantes, gerar convite, desvincular membro, auditoria | backup integral e resgate pela web; auditoria Android seleciona campos; consulta admin exige rede e validade de 5 min |
| Offline | cache cifrado, fila de operações suportadas | não garante todos os fluxos offline; revogação remota exige comunicação; janela geral 24h |
| Atualização | GitHub Releases, SHA256, pacote, certificado, versão, instalação autorizada | mantém pacote nativebeta e formato de release; não mudar canal ou chave |
| Aparência | tema sistema/claro/escuro, navegação nativa | não é cópia pixel a pixel do navegador |

## Critérios de saída

- Aprovar CI e confirmar APK e update.json da release android-beta-31.
- Testar atualização 1.9.7 -> 2.0.0 preservando dados, fila, configurações e assinatura.
- Validar notificações sem consulta manual, e registrar diagnóstico se falhar.
- Testar duas contas da mesma família e uma conta de outra família, com administrador/membro; usar dados de teste para revogação e desvinculação.
- Comparar totais de dashboard, relatórios, carteiras, cartões, faturas, recorrências, caixinhas, orçamento e projeções com a web.
- Testar concorrência, fila, modo avião, reconexão, bloqueio durante login e exportação, revogação e perda de privilégio admin.
- Testar comprovantes privados e compartilhamento explícito de relatórios; confirmar políticas reais das fases 16/19/20/29/30/31 e migrações 32–40.
- Revisar diferenças acima com proprietário. Decidir se recursos web-only são aceitáveis; se não, implementar antes da estabilidade.
- Não promover a release para estável antes de homologação. CI usa emulador sem conta real. Não executar novas migrações nem alterar produção nesta candidata.

## Continuidade

Ciclo 2: 1.9.7 + 2.0.0-beta. Após a entrega, gerar prompt cumulativo com commit, release e pendências reais. Próximo trabalho: homologação e correções pontuais; se necessário incrementar versionCode para nova release, nunca sobrescrever APK publicado.
