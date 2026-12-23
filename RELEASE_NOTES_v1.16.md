# TrueManager v1.16

## Novidades
- **Snapshots no TrueNAS 25.04 e 25.10.** O separador Dados → Snapshots, que até aqui só aparecia na 27, passa a existir também nestas versões, com as mesmas funções: listar (com filtro e opção de incluir filhos), criar, clonar para um dataset novo, reverter e eliminar. Reverter para um snapshot com outros mais recentes continua a pedir "Confirmo".

## Corrigido
- **Ficheiros:** abrir a pasta `.zfs/snapshot` na 25.x dava o erro "ZFS attributes are not supported". Já abre, e as pastas grandes carregam mais depressa.
- Mensagens de erro com caminhos longos já não saem da caixa.

Lista completa: [CHANGELOG](https://github.com/ToshGate/TrueManager/blob/main/CHANGELOG.md) · Instruções: [README](https://github.com/ToshGate/TrueManager/blob/main/README.md)

## Instalar
- Android 11 ou superior. Descarrega `TrueManager-v1.16.apk` abaixo.
- Assinado com a chave do projeto (`CN=ToshGate`, SHA-256 `58:97:DE:E9:…:B7:03`): instala por cima das versões anteriores da TrueManager sem perder dados.

> Desenvolvido com a ajuda de IA.
