# Financeiro PRO — Manual do usuário
Web: https://financesfamily.vercel.app/ · Android: releases oficiais do repositório. Sistema de registros manuais, não integração bancária.
## Começar
Abra a web para cadastrar conta, recuperar senha, criar família ou aceitar convite. Cada integrante deve usar sua própria conta. Admin gerencia integrantes e permissões. No Android, instale somente o APK oficial assinado e entre com a mesma conta; use bloqueio de tela.
## Uso diário
- Visão geral: selecione o mês; saldo consolidado inclui histórico e carteira conforme o modelo. Central de pagamentos separa despesas confirmadas pagas/pendentes pelo vencimento, não pelo dia efetivo de pagamento. Receitas e transferências não compõem o percentual.
- Lançamentos: escolha tipo, valor, categoria, carteira, vencimento e situação. Confira os dados antes de salvar. Parcelas e recorrências têm fluxos próprios; exclusões de série devem ser deliberadas. Edição e exclusão respeitam permissões do autor/admin.
- Carteiras: registre transferências pelo recurso próprio; não as duplique como despesas. Cartões: configure fechamento e vencimento, confira limites e liquide compras pela fatura quando vinculadas.
- Caixinhas/metas: reserve valores e registre movimentações pelo módulo de metas. Não confunda saldo reservado com dinheiro livre.
- Calendário e planejamento: revise vencimentos e projeções; previsões não são valores liquidados.
- Relatórios: escolha período e autor; confira os totais antes de exportar PDF/CSV. Guarde comprovantes e relatórios em local privado.
## Sincronização e acesso offline
Web precisa de internet. Android permite consultar a última cópia válida e operações suportadas em fila; dados pendentes não entram nos totais confirmados. Após reconectar, sincronize e confira o estado da fila. Não apague dados locais ou desinstale com fila pendente. Acesso offline é limitado e pode exigir revalidação (janela geral 24h).
## Notificações e atualizações
Mais > Notificações e atualizações: habilite avisos de versão, permissão Android e download automático via Wi-Fi não tarifado se desejar. A consulta periódica é programada a cada 30 min, mas pode atrasar pelo Android. A instalação exige confirmação. Consulte o diagnóstico se necessário. Web atualiza pelo Vercel; reabra a página e confira /version.json.
## Segurança
Nunca compartilhe senha, convite ativo, backup ou comprovante. Use contas individuais, bloqueio de tela e logout em dispositivos não confiáveis. Admin deve revogar membros que não precisam de acesso. Em caso de erro, preserve dados e fila; procure o mantenedor antes de limpar armazenamento.

## Pagamento com valor real (Web 2.0.1 e Android 2.1.0)
Ao registrar pagamento de despesa pendente, informe o valor do comprovante e anexe o arquivo. Admin/autor podem corrigir o valor. A baixa altera somente a ocorrência atual; a previsão da recorrência continua. Para contas variáveis, não use baixa automática. Recurso exige migração 041 e conexão; faturas seguem fluxo separado.
