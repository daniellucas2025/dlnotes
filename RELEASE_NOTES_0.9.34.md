# DL Notes 0.9.34 (versionCode 82)

## Novidades
- Nova ação **Duplicar caderno** no menu de opções de uma nota.
- A cópia preserva conteúdo rico, texto simples, escrita manual, anexos, pasta, etiquetas, cor, capa, bloqueio, páginas marcadas, tipo de documento, dados de mapa mental e workspace.
- Cada cópia recebe novo identificador e datas próprias, fica ativa mesmo quando a origem estava na lixeira e não herda o estado de favorita.
- Anexos e capas locais são compartilhados por caminho entre os registros para evitar duplicação de arquivos grandes.

## Compatibilidade
- Sem alteração no schema Room; não exige migração.
- Mantém o applicationId, minSdk e arquitetura Android existentes.

## Validação
- Executar os testes unitários e builds full/limited em ambiente Android/Gradle.
- Assinar os APKs com o keystore original de release.
- Testar instalação por cima da versão anterior, duplicação de notas/PDF/mapas mentais e sincronização.
