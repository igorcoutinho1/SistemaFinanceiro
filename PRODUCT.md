# Financeiro PRO

<!-- impeccable:product-schema 1 -->

## Platform

adaptive

## Users

Pessoas que organizam as próprias contas e famílias que dividem despesas. Cada integrante entra com sua conta. Quem administra a família também gerencia convites e permissões.

## Product Purpose

Ajudar a família a responder três perguntas do dia a dia. Quanto temos disponível? O que ainda vence neste mês? Como uma compra de hoje afeta as próximas faturas? Para tomar essas decisões, os integrantes precisam reconhecer os mesmos lançamentos, valores e vencimentos na web e no Android.

## Operating Context

Na web, a família lança receitas e despesas, consulta o calendário, acompanha cartões e metas e exporta relatórios. No Android, pode consultar dados já sincronizados e registrar operações com suporte offline. Quando uma operação fica na fila, a interface precisa indicar se ela já chegou ao servidor.

## Capabilities and Constraints

- Uma despesa parcelada compromete mais de um mês. Fatura, limite disponível e saldo da carteira têm significados distintos e precisam conservar seus rótulos.
- As permissões por família e por integrante se aplicam aos lançamentos, comprovantes e relatórios. A autorização depende das políticas do banco.
- A apresentação de saldos deve preservar os cálculos, o sinal dos valores e a distinção entre saldo do período e acumulado anterior.
- A versão web é uma PWA responsiva em português brasileiro. O aplicativo Android também tem fluxos nativos. A matriz de paridade registra quais operações dependem da web, da conexão ou de dados já consultados.

## Accessibility & Inclusion

Os temas claro e escuro precisam manter os valores legíveis. Rótulos, sinais e ícones ajudam a distinguir receita, despesa e aviso. A interface web respeita a preferência por movimento reduzido e permite operar formulários com teclado e controles com toque.

## Evidence on Hand

- [Arquitetura e dados da família](docs/ARQUITETURA.md)
- [Critérios de interface e acessibilidade da web](docs/UIUX_V1.md)
- [Matriz de paridade do Android na branch do aplicativo](https://github.com/igorcoutinho1/SistemaFinanceiro/blob/feature/unslop-android-design-system/docs/ANDROID_PARITY_2.md)
