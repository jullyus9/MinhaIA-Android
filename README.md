# MinhaIA Android

Aplicativo Android leve de assistente de IA, desenvolvido em Kotlin e Jetpack Compose.

## Recursos da versão 1.0
- Interface azul e preta, adaptada para celular.
- Conversas com histórico local.
- Integração com APIs compatíveis com o formato OpenAI Chat Completions.
- Endpoint, modelo e chave configuráveis no próprio aplicativo.
- Compilação automática do APK pelo GitHub Actions.

## Como usar
1. Instale o APK gerado pelo workflow **Build MinhaIA Android**.
2. Abra Configurações dentro do app.
3. Informe um endpoint HTTPS compatível, o identificador do modelo e sua chave de API.
4. Salve e comece uma conversa.

A chave de API é armazenada nas preferências privadas do aplicativo neste aparelho. Não coloque chaves em arquivos do repositório nem compartilhe o APK com uma chave pessoal embutida.

## Compilar
Com JDK 17, Android SDK e Gradle 8.9 ou compatível:
`gradle assembleDebug`

O APK de depuração é gerado em `app/build/outputs/apk/debug/app-debug.apk`.
