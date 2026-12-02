# DL Notes 0.9.35 (versionCode 83)

## Novidades
- Sincronização com detecção de alterações concorrentes em notas usando comparação de três vias (última versão sincronizada, aparelho local e Google Drive).
- Quando os dois lados alterarem a mesma nota desde a última sincronização concluída, a versão remota permanece no registro original e a edição local é preservada em uma cópia identificada como conflito deste aparelho.
- Serialização das sincronizações no aparelho para evitar duas operações simultâneas disputando o mesmo backup.
- Falhas na sincronização de anexos e capas deixam de ser ignoradas: a operação informa erro e pode ser tentada novamente, em vez de declarar sucesso incompleto.
- Downloads de anexos usam arquivo temporário e validam tamanho e MD5 antes de substituir o destino local.
- Anexos alterados no mesmo caminho são comparados pelo MD5 e reenviados ao Drive quando o conteúdo muda, usando streaming para evitar carregar arquivos grandes inteiros na memória.
- Preserva a duplicação de cadernos introduzida na 0.9.34.

## Compatibilidade
- Sem alteração no schema Room.
- Mantém o formato do backup existente e continua aceitando o backup JSON legado e o backup GZIP.
- Em aparelhos que ainda não possuem uma referência de sincronização anterior, o comportamento inicial continua usando a regra por data; a detecção de conflito passa a valer após uma sincronização concluída nesta versão.

## Validação pendente
- Executar testes unitários e builds Full/Limited com Gradle e SDK Android.
- Testar dois aparelhos editando a mesma nota offline, incluindo anexos e mapas mentais.
- Testar falha de rede durante upload/download e confirmar que o status não informa sincronização completa.
- Assinar com o keystore original e validar atualização por cima da versão anterior.
