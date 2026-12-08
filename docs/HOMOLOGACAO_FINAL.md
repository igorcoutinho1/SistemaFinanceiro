# Fase 5 — homologação geral
Base: Android 2.0.6-beta (37), Web 1.1.3; deploy Vercel relatado aprovado pelo usuário. Candidata Web 1.1.4 / Android 2.0.7-beta (38). Sem novas funcionalidades, SQL, alterações de chave, pacote, RLS ou dados. Release beta autorizada para teste pelo mesmo fluxo, condicionada a CI web e Android, assinatura e upgrade de 37; não equivale a release estável.
## Evidência automatizada
- Mesmos 7 cenários fictícios de centavos, despesas pagas/pendentes, receitas, transferências, arredondamento e vazio nos dois clientes. Web compara central e calendário.
- Limites de cartão, totais familiares, autorização local para excluir, decisões de sincronização/revogação, tipo/tamanho de comprovante e rejeição de URL externa.
- Build estático: somente páginas, recursos e metadados públicos; verifica saída, versão, arquivos e exclusão de scripts/configuração de build.
- Testes Java existentes de finanças, carteira, cartão, fatura, metas, recorrência, acesso, relatórios, sincronização, notificação e atualização; lint, assinatura e emulador API36.
## Aceite manual — usar contas e lançamentos fictícios
| ID | Cenário | Resultado esperado |
|---|---|---|
| H01 | Abrir web de produção e conferir /version.json | 1.1.4, login, CSS e JS carregam |
| H02 | Atualizar 37 para 38 pelo app | Detecta nova versão, assinatura aceita, dados e sessão preservados |
| H03 | Avisos e download em Wi-Fi, sem consulta manual | Notificação e diagnóstico em segundo plano; instalação confirma no Android |
| H04 | Mesma família, admin e membro em dois clientes | Criar/editar/pagar despesa fictícia; sincronizar uma vez, sem duplicar; comparar totais e listas |
| H05 | Conta de outra família | Não vê nem altera registros da família A; validar RLS no banco com contas próprias |
| H06 | Despesa offline e reconexão | Fila persiste, sincroniza uma única vez; sem contabilizar antes da confirmação |
| H07 | Carteiras, transferências, cartão, faturas, recorrências, metas | Totais coerentes nos dois clientes; sem dupla contagem |
| H08 | Comprovante privado e relatórios PDF/CSV | Acesso autorizado, totais corretos, nenhuma exposição entre famílias |
| H09 | Logout/revogação de membro de teste | Dados locais protegidos e acesso revogado após reconexão |
| H10 | Tema claro/escuro, celular, desktop, desempenho | Sem sobreposição, travamento ou regressão; observar aparelhos reais |
## Saída
Registrar aprovado/reprovado e evidência de cada teste. Não executar SQL ou operações destrutivas em dados reais. Não declarar isolamento RLS verificado por testes locais; validar políticas implantadas e RPCs separadamente. Confirmar diferenças web-only descritas em ANDROID_PARITY_2.md. Fase 6 somente após aceite, plano de backup/recuperação e documentação. Não trocar applicationId ou certificado; o nome de canal beta precisa permanecer compatível com o atualizador até uma migração explicitamente testada.

## Registro de aceite — Fase 5
Usuário informou aprovação de todos os 11 itens: Web 1.1.4, Android 2.0.7, notificação automática, login/dados, sincronização familiar, central e totais, offline/reconexão, carteiras/cartões/faturas/caixinhas, PDF/comprovantes, permissões/isolamento, temas. Execução 48031247220: web, Android e publicação aprovadas; release android-beta-38, manifesto 38, SHA-256 45e53b005b2eedfd5d0adb19bfb0be220afb6b6e74ec3bca2b8500f5e8c9eafd. Aceite funcional informado pelo proprietário, não auditoria independente do Supabase. Nenhum novo teste destrutivo em produção.
