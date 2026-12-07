# Financeiro PRO — Unslop / Design System, fase 1

Direção: gestão financeira individual e familiar; caráter confiável, organizado e preciso; universo de extratos; destaque nos valores e gráficos; assinatura futura no estado de sincronização. Crédito: [Unslop, Damir Sokolovsky (@heydamir)](https://github.com/heydamir/unslop), CC BY 4.0.

Base web: 11681c0e727be5ab3153a1b20f89947d39810b37. Base Android: 9267b737d98b37555732eda74ab4ee02d9a2e6ce.

Auditoria estática: CSS com tokens e sobrescritas acumuladas, emojis no menu, espaçamentos 5/10/14/15px, pesos fortes, transition all, escala no hover e fundo radial do login; Android usa outra rampa neutra, texto em negrito, raios e espaçamentos variáveis e cartões de saldo azuis. Já existem temas, foco, redução de movimento, cores semânticas e ícones Android. Sem captura autenticada ou testes em conta real.

Contrato visual:
- Claro: fundo #F4F5F7, cartão #FFFFFF, texto #18212E, secundário #475569, borda #D5DBE3, azul #1D4ED8, positivo #166534, negativo #B91C1C.
- Escuro: fundo #111317, cartão #1C2027, texto #F1F3F6, secundário #BAC3D0, borda #414956, azul #93B9FF, positivo #86EFAC, negativo #FCA5A5.
- Botão principal #1D4ED8 com branco nos dois temas; seleção clara #E8EFFF e escura #202F4D.
- Escala 4/8/12/16/20/24/32; raio controle 8, cartão 16; alvo web 44px e Android 48dp; hierarquia por tamanho. Não alterar cálculos.
- Manter logo, BRL, ícones locais e sem CDN adicional.

Web fase 1: tokens extraídos, componentes CSS, menu SVG, rótulos de autenticação, pesos, espaçamento e movimento. IDs e handlers, JS financeiro, CSP, service worker, RLS e banco preservados. Layouts e textos dinâmicos restantes em fases posteriores. VERSION 1.1.0 candidata; workflow legado da main exige 1.0.0, revisar antes de promoção; confirmar configuração Vercel. Não fazer merge nesta etapa.

Homologação: 320/360/390/768/1024/1280/1920, ambos os temas, foco e teclado, menu admin oculto, notificações, contraste e valores positivos/negativos/zero; login, recuperação, lançamentos, permissões, gráficos e estabilidade. Não usar dados reais em testes destrutivos.
