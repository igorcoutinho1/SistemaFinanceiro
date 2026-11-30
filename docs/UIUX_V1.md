# Revisão UI/UX — versão 1.0 (candidata)

Base feature/fase19. Nenhuma migração SQL nova. É necessário ter executado 019 e anteriores para usar todos os módulos. Não muda RLS, cálculos, RPCs nem valores gravados.

Tema claro/escuro em login, menu e confirmação de cadastro; preferência local no navegador (segue sistema até escolher). Paleta azul, verde, vermelho e neutros. Saldo e acumulado em superfície neutra, cor pelo sinal; zero neutro. Despesas exibidas em vermelho pelo sentido de saída; receitas em verde. Avisos de teto preservados por rótulo/ícone, azul para aproximação e vermelho para excedente. Menu recolhível até 1024px, grids fluidos, alvos de toque de 44px, tabelas com scroll próprio e modais com altura limitada. Respeita redução de movimento. PWA theme-color acompanha o tema no navegador; não altera ícones anteriores.

Homologar em larguras 320, 360, 390, 768, 1024, 1280, 1920 em ambos os temas. Verificar login, menu, dashboard, filtros, relatórios, faturas, busca, caixinhas, auditoria, configurações, todos os modais e comprovantes. Testar valores positivo, negativo, zero, textos longos, rolagem de tabela, toque, teclado e mudança de tema após recarregar. Não usar dados reais em teste de operações destrutivas. Verificação estática e contraste calculado não substituem testes de layout em dispositivos/navegadores reais. Main permanece intacta.
