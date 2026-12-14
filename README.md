# MinhaIA Android 1.2

Aplicativo Android leve de assistente de IA, desenvolvido em Kotlin e Jetpack Compose.

## Recursos da versão 1.2
- Interface azul e preta, adaptada para celular.
- Conversas com histórico local.
- Integração com APIs compatíveis com OpenAI Chat Completions.
- Endpoint, modelo e chave configuráveis no próprio aplicativo.
- **Entrada por voz em português (pt-BR):** toque no microfone, fale e o Android converte a fala em texto; o aplicativo envia o texto automaticamente à IA.
- Solicitação de permissão do microfone somente quando o usuário toca no botão.
- Compilação automática do APK pelo GitHub Actions.

## Como usar
1. Instale o APK gerado pelo workflow **Build MinhaIA Android**.
2. Abra Configurações dentro do app.
3. Informe um endpoint HTTPS compatível, o identificador do modelo e sua chave de API.
4. Salve. Toque no microfone, permita o acesso e fale sua mensagem. Após a transcrição, o texto é enviado automaticamente à IA.

O reconhecimento usa o serviço de fala disponível no Android/aparelho e pode exigir conexão ou um serviço de reconhecimento instalado. A conversão de fala em texto usa o serviço de reconhecimento do Android e não precisa da chave da API. Para receber respostas da IA, ainda é necessário configurar uma chave de API válida, armazenada nas preferências privadas do aplicativo neste aparelho. Não coloque chaves em arquivos do repositório nem compartilhe o APK com uma chave pessoal embutida.

## Compilar
Com JDK 17, Android SDK e Gradle 8.9 ou compatível:
`gradle assembleDebug`

O APK de depuração é gerado em `app/build/outputs/apk/debug/app-debug.apk`.