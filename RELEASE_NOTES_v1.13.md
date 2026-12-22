# TrueManager v1.13

Primeira versão publicada no GitHub.

## Novidades
- **Explorador de ficheiros** em Dados → Ficheiros: navegar, pesquisar, ver texto e imagens, descarregar, enviar, criar pastas, mudar o dono, apagar, mudar o nome, mover e copiar.
  - Como a API do TrueNAS não tem apagar/mover/mudar o nome, estas operações correm através de uma tarefa agendada temporária como root, criada, executada e apagada logo a seguir. Durante uns segundos aparece em Sistema → Tarefas agendadas.
  - Recusa pontos de montagem, pastas com datasets lá dentro, `.zfs`, as áreas `ix-*` e caminhos fora de `/mnt/<pool>`. Nunca substitui ficheiros sem perguntar.
- **Snapshots de segurança** antes de apagar, mover, mudar o nome ou substituir (opção marcada por omissão).
- **Limpeza automática no próprio NAS**: uma tarefa agendada nativa apaga só os snapshots `@truemanager-AAAAMMDD-HHMMSS` com mais de N dias (30 por omissão). Funciona mesmo com a app desinstalada e nunca apaga pools, datasets nem outros snapshots.
- **Histórico de ações** em Sistema: tudo o que a app apaga ou altera fica registado só no telemóvel, com os passos e o resultado. Nunca é apagado automaticamente. Não ficam registos da app no NAS.

Lista completa: [CHANGELOG](https://github.com/ToshGate/TrueManager/blob/main/CHANGELOG.md) · Instruções: [README](https://github.com/ToshGate/TrueManager/blob/main/README.md)

## Instalar
- Android 11 ou superior. Descarrega `TrueManager-v1.13.apk` abaixo.
- Assinado com a chave do projeto (`CN=ToshGate`, SHA-256 `58:97:DE:E9:…:B7:03`): instala por cima das versões 1.x anteriores da TrueManager sem perder dados.
- A antiga **NAS Lite** tem outro package: instala-se ao lado e não migra os logins.

> Desenvolvido com a ajuda de IA. Experimenta as funções que apagam dados primeiro em pastas sem importância.
