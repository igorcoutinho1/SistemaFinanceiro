# Financeiro PRO Android — Beta 1.0.0

Aplicativo Android TWA para https://financesfamily.vercel.app/, endereço registrado como homepage do repositório. Confirme no dispositivo que este é o domínio de produção correto. Não cria outro backend nem copia dados. Autenticação, RLS, comprovantes, relatórios e notificações continuam no serviço web.

## Instalar imediatamente (PWA)

Abra o site no Chrome para Android e use o menu > Instalar app ou Adicionar à tela inicial, conforme disponível. Não precisa de APK nem novas migrações.

## APK beta

Branch feature/android-v1, Android 8.0+ (API 26), compile SDK 36, target 35, JDK 17, Gradle 8.13, Android Browser Helper 2.8.0. O workflow Android Beta - APK compila e roda lint, verifica a assinatura e disponibiliza ZIP com APK e checksum em Artifacts. Abra Actions > Android Beta - APK > execução concluída > Artifacts > Financeiro-PRO-Android-Beta. Extraia o APK, confira o checksum e instale no próprio dispositivo de teste; não distribua como produção. Android poderá solicitar permissão temporária para instalar apps dessa fonte. Desative-a após instalar.

APK debug utiliza assinatura de teste gerada no runner, que pode mudar entre builds; pode ser necessário desinstalar a beta antes de instalar outra compilação. O pacote beta é br.com.financeiropro.app.beta, separado do futuro pacote de produção br.com.financeiropro.app. Não publique a assinatura debug no domínio de produção.

## Compilação local

Abra android/ no Android Studio compatível com AGP 8.11, selecione JDK 17 e SDK 36, sincronize Gradle 8.13 ou execute gradle -p android :app:assembleDebug :app:lintDebug com essa versão instalada. Não há wrapper binário versionado; CI instala a versão explicitamente.

## Próxima etapa: APK definitivo

Gere chave de assinatura de produção dedicada no Android Studio, guarde keystore e senha fora do Git e faça backup seguro. Gere APK release ou AAB assinado. Extraia impressão SHA-256 do certificado público (não chave privada). Somente então publique frontend/.well-known/assetlinks.json associando domínio ao pacote definitivo e à impressão real. Valide via HTTPS sem redirecionamento e teste TWA em tela cheia. Até essa verificação, a barra do navegador pode aparecer (Custom Tab), por segurança. Não desabilite verificação de origem. Publicação na Play Store é etapa separada; revisar requisitos vigentes.

## Segurança e homologação

Não há .env, chave de banco, token, JavaScript bridge ou WebView customizada no APK. URL inicial fixa em HTTPS; navegador gerencia sessões e downloads. Manifesto próprio não solicita contatos, localização, SMS, câmera ou armazenamento. Dependências podem incluir permissões de suporte: conferir manifesto mesclado no build. Segurança financeira depende do servidor e RLS/RPCs. Sessão pode ser compartilhada com navegador; logout e proteção do dispositivo são importantes.

Testar login, logout, tema, teclado, navegação voltar, duas famílias, PDF/CSV, seleção de comprovante e abertura do link temporário, Telegram, recuperação e convite, falta de conexão, retorno do segundo plano. Sem push nativo ou modo financeiro offline nesta beta. Compilação e teste físico só após confirmação. Nenhum SQL adicional é necessário.

## Android 02 — validação de compilação

O workflow é acionado por pushes na branch Android, sem filtro de caminhos. Antes de compilar, verifica padrões de segredos; depois verifica assinatura, SHA-256, pacote beta e API mínima. O arquivo apk-info.txt lista metadados e permissões do APK efetivamente gerado. O relatório lint é separado. Nenhuma alteração na main, frontend ou Supabase.

## Beta 1.0.1 — correção de inicialização

O APK 1.0.0 foi instalado, mas relatado como encerrando imediatamente. A biblioteca ABH 2.8.0 chama setComponentEnabledSetting para ManageDataLauncherActivity no startup, mesmo quando o app não declarou esse componente. O manifesto agora declara a Activity interna (não exportada), com URL fixa. O launcher descarta intents externos e oferece fallback para Custom Tabs ou navegador HTTPS em falhas síncronas. Não desabilita a verificação de origem TWA. Causa concreta identificada no código, ainda sem logcat do dispositivo para confirmação. O workflow verifica o manifesto efetivamente compilado. Nova versão 1.0.1-beta, versionCode 2; desinstalar beta anterior se a assinatura de debug variar. Não altera dados, site ou banco. Teste físico necessário.

## Beta 1.0.2 — revisão da inicialização

O APK 1.0.1 foi confirmado íntegro, mas o dispositivo físico continuou encerrando sem novo stack trace. Removida a dependência Android Browser Helper do launcher e substituída por Activity Android persistente com AndroidX Custom Tabs 1.8.0. Abre automaticamente uma URL HTTPS fixa após receber foco, mantém tela nativa de retorno/tentativa e usa navegador padrão se Custom Tabs não estiver disponível. Não usa TWA nesta beta, nem WebView, JS bridge, armazenamento de credenciais ou associação de assinatura debug. A barra do navegador é esperada. Versão 1.0.2-beta (versionCode 3). CI exige instalação, lançamento, processo vivo, solicitação de handoff e ausência de crash observado em emulador API 36 antes de publicar o APK. Isso não prova carregamento da página, login, sincronização, funcionamento em todos os aparelhos ou sucesso do emulador antes da execução. Relatórios separados do APK. Sem alterações no frontend, Supabase ou main. A assinatura definitiva/TWA de tela cheia será retomada após validação física e configuração do vínculo de domínio.
