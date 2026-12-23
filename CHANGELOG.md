# Changelog

Todas as alterações relevantes da TrueManager.

## [1.17] - 2026-12-23
### Adicionado
- **Espaço dos snapshots.** No separador Snapshots, um cartão mostra quanto ocupam no total (o que se liberta apagando todos) e a percentagem do dataset; com "Incluir filhos", também a divisão por dataset. Ao fazer scroll, o total passa para uma barra fixa no topo; tocar nela volta ao início.
- Na lista de Datasets, os que têm snapshots mostram o espaço que estes ocupam.
### Alterado
- O peso de cada snapshot (o que se liberta apagando só esse) passa a aparecer em destaque, à direita.

## [1.16] - 2026-12-23
### Adicionado
- **Snapshots no TrueNAS 25.04 e 25.10**: o separador Dados → Snapshots e a ação "Snapshots" de cada dataset, até aqui só na 27, passam a existir também na 25.x (listar, criar, clonar, reverter e eliminar), através de `pool.snapshot.*`. Criar e clonar ficam também no histórico de ações.
### Corrigido
- Ficheiros: abrir `.zfs/snapshot` na 25.x dava "[EFAULT] … ZFS attributes are not supported". A app passou a pedir ao TrueNAS só os campos que usa, o que também torna as pastas grandes mais rápidas.
- Mensagens de erro com caminhos longos passam a partir a linha em vez de saírem da caixa.

## [1.15] - 2026-12-23
### Alterado
- Eliminar dataset: a janela de espera diz o que está a verificar em cada momento: primeiro "A verificar snapshots protegidos…" e depois "A verificar dependências de «dataset»…". As duas verificações voltam a correr uma a seguir à outra, para que as duas mensagens apareçam sempre.

## [1.14] - 2026-12-23
### Corrigido
- Eliminar dataset: a janela abre logo, com "A verificar snapshots protegidos e o que usa…", em vez de o ecrã ficar vazio uns segundos até aparecer a confirmação. As duas verificações correm em paralelo (mais rápido) e é possível cancelar durante a espera.
- Os botões das VMs ligadas passam para a linha seguinte em vez de saírem do ecrã nos telemóveis mais estreitos.

## [1.13] - 2026-12-20
### Adicionado
- **Explorador de ficheiros** (Dados → Ficheiros): navegar em `/mnt/<pool>`, pesquisar, ver detalhes, ver texto e imagens, descarregar, enviar, criar pastas, mudar o dono, e apagar, mudar o nome, mover e copiar através de uma tarefa agendada temporária como root.
- **Snapshots de segurança** (`<dataset>@truemanager-AAAAMMDD-HHMMSS`) antes de apagar, mover, mudar o nome ou substituir, com a opção marcada por omissão.
- **Limpeza automática no NAS**: tarefa agendada nativa do TrueNAS que apaga só esses snapshots ao fim de N dias (30 por omissão), sem depender da app. Deteta alterações à tarefa e permite repor o comando original.
- **Histórico de ações** (Sistema): todas as ações destrutivas ficam registadas só no telemóvel, com os passos e o resultado; nunca é apagado automaticamente. Filtrar, pesquisar, partilhar, guardar e limpar.
### Alterado
- O ícone da secção Datasets passou a ser o de base de dados.

## [1.0 – 1.12] - 2026-12
Primeiras versões com o nome TrueManager (sucessora da NAS Lite, com outro package).
### Adicionado
- Login rápido com impressão digital ao abrir a app; nome da ligação pedido só depois do 2FA e editável mais tarde.
- Registos dos contentores das apps em todas as versões suportadas.
- Apps: ordenar o separador "A correr" por nome ou updates primeiro; editar a configuração; apagar com opção de remover imagens, ix-volumes e o dataset exclusivo da app (com verificação de exclusividade e libertação de holds ZFS).
- Gestão de VMs: criar, definições, dispositivos, ecrã, clonar e eliminar.
- Painel personalizável (largura e altura dos cartões) com informações de sistema.
- Ícones Tabler.
### Alterado
- Todas as confirmações por escrita pedem a palavra **Confirmo** (EN "Confirm").
### Corrigido
- Ordem da árvore de datasets com nomes que só diferem em maiúsculas.
- Apagar datasets com snapshots protegidos por hold.
