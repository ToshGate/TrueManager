<p align="center">
  <img src="app/src/main/assets/www/icon.svg" width="96" alt="TrueManager">
</p>

<h1 align="center">TrueManager para Android</h1>

<p align="center">
  <img alt="Android 11+" src="https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Versão" src="https://img.shields.io/badge/versão-1.17-blue">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white">
  <img alt="TrueNAS SCALE" src="https://img.shields.io/badge/TrueNAS%20SCALE-25.04%20%7C%2025.10%20%7C%2027-0095D5?logo=truenas&logoColor=white">
  <img alt="Licença MIT" src="https://img.shields.io/badge/licença-MIT-green">
  <img alt="Desenvolvido com IA" src="https://img.shields.io/badge/desenvolvido%20com-IA-orange">
</p>

<p align="center">App leve (~1,8 MB) para gerir TrueNAS SCALE <b>25.04, 25.10 e 27</b> a partir do telemóvel.</p>

Usa só a API JSON-RPC 2.0 sobre WebSocket (`wss://NAS/api/current`). A API REST já não é usada, porque desaparece na 27.

> [!NOTE]
> Esta app foi desenvolvida com a ajuda de inteligência artificial (Claude, da Anthropic). O código foi revisto e testado, mas usa-a por tua conta e risco, sobretudo nas funções que apagam dados. Não é um produto oficial da iXsystems nem do TrueNAS.

## Capturas de ecrã

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/01-login.png" width="200" alt="Login"><br><sub>Login</sub></td>
    <td align="center"><img src="docs/screenshots/02-painel.png" width="200" alt="Painel"><br><sub>Painel</sub></td>
    <td align="center"><img src="docs/screenshots/03-datasets.png" width="200" alt="Datasets"><br><sub>Datasets</sub></td>
    <td align="center"><img src="docs/screenshots/04-ficheiros.png" width="200" alt="Ficheiros"><br><sub>Ficheiros</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/05-apps.png" width="200" alt="Apps"><br><sub>Apps</sub></td>
    <td align="center"><img src="docs/screenshots/06-vms.png" width="200" alt="VMs"><br><sub>VMs</sub></td>
    <td align="center"><img src="docs/screenshots/07-sistema.png" width="200" alt="Sistema"><br><sub>Sistema</sub></td>
    <td align="center"><img src="docs/screenshots/08-historico.png" width="200" alt="Histórico de ações"><br><sub>Histórico de ações</sub></td>
  </tr>
</table>

<p align="center"><sub>Capturas geradas com um NAS simulado e dados fictícios.</sub></p>

## Instalar
1. Descarrega `TrueManager-v1.17.apk` em [Releases](https://github.com/ToshGate/TrueManager/releases) (Android 11 ou superior).
2. Abre-o e autoriza "Instalar apps desconhecidas" para o gestor de ficheiros/navegador.
3. Abre a **TrueManager**, escreve o IP do NAS e entra.

Se o NAS tem certificado auto-assinado (o padrão do TrueNAS), a app mostra a impressão digital SHA-256 e pergunta se confias.
Compara-a com a da WebUI (Credenciais → Certificados). A partir daí fica memorizada. Se o certificado mudar, a app avisa.

## Idiomas
Português (Portugal) e inglês. Escolhe em **Sistema → Idioma / Language** ou no seletor 🌐 do ecrã de login:
- **Automático** (padrão): português se o Android estiver em português, inglês em qualquer outra língua.
- **Português** ou **English**: fixo, independentemente da língua do telemóvel.

A escolha aplica-se também às notificações, aos nomes dos canais nas definições do Android e ao pedido de impressão digital.
Os textos que vêm do próprio TrueNAS (alertas, changelogs, registos) aparecem na língua do NAS.

Para acrescentar outra língua: em `index.html`, cria `I18N.<código>` com `exact` (frase PT → tradução) e `patterns`, e junta a opção em `langSelect`. Em `I18n.kt`, acrescenta os textos nativos.

## Funcionalidades
- **Login**: palavra-passe + 2FA (TOTP), ou chave API. Login rápido com a chave guardada no **Android Keystore**, desbloqueada por **impressão digital/rosto/PIN do ecrã**.
- **Painel**: CPU, RAM/ARC, rede (só placas físicas/agregações, com % da velocidade da ligação e detalhe por interface), leitura/escrita de todos os discos, pools.
- **Armazenamento**
  - *Datasets*: árvore colapsável (abre recolhida, só com as pools; toca na seta ou no nome para expandir; "Expandir/Recolher tudo"; o filtro mostra resultados com o caminho completo). Criar (dataset/zvol, quota, compressão, encriptação) **e partilhar logo por SMB e/ou NFS**. Eliminar com verificação do que está a usar o dataset.
  - *Partilhas*: listar, ativar/desativar, remover, criar para datasets existentes. Oferece iniciar o serviço SMB/NFS se estiver parado.
  - *Discos*: modelo, série, pool, **temperatura**, alertas por disco, **testes SMART curto/longo** (por disco ou todos).
  - *Tarefas*: **scrubs** (agora/parar), **snapshots periódicos**, **replicação** e **Cloud Sync**: ativar/desativar, executar agora, estado, erros e progresso.
- **Sino de alertas** no topo de todos os ecrãs, com contador (vermelho se houver críticos). Abre um painel com os alertas (dispensar, dispensar todos, repor) e as definições de notificações.
- **Apps**: filtros Todas / Com updates / A correr / Paradas e, em Todas e Com updates, menu "Ordenar por" (Nome / Ligadas primeiro / Desligadas primeiro) (tudo memorizado); iniciar, parar, reiniciar, atualizar (com changelog e snapshot dos host paths ativo por omissão), atualizar todas, abrir portal.
- **Registos das apps**: botão "Registos" nas apps a correr, a arrancar ou falhadas. Em direto, com escolha do contentor, últimas 200/1000 linhas, "Seguir" e "Copiar". A transmissão para ao fechar a janela.
- **Snapshots** (25.04, 25.10 e 27): sub-separador em Dados e ação "Snapshots" em cada dataset. Listar (com filtro e opção de incluir filhos), criar, clonar para um dataset novo (para recuperar ficheiros sem mexer no original), reverter (avisa quantos snapshots mais recentes serão eliminados e o que está a usar o dataset) e eliminar. A app usa `pool.snapshot.*` na 25.x e `zfs.resource.snapshot.*` na 27. Mostra o espaço que os snapshots ocupam no total (`usedbysnapshots`, o que se liberta apagando todos), com a divisão por dataset quando se incluem os filhos, e o peso de cada snapshot (o que se liberta apagando só esse). Ao fazer scroll, o total fica numa barra fixa no topo. Na lista de Datasets, os que têm snapshots mostram o espaço que estes ocupam.
- **VMs** e containers LXC: ligar, desligar, reiniciar, suspender, forçar.
- **Sistema**: serviços, alertas, reiniciar/desligar, **verificar e instalar atualizações** do TrueNAS com progresso.
- **Notificações** (sino → Notificações): alertas críticos (ou também avisos) do TrueNAS no telemóvel, verificados em segundo plano a cada 15 min a 6 h, opcionalmente só em Wi-Fi, e aviso opcional de "NAS inacessível". Tocar na notificação abre o painel de alertas. Um alerta que desaparece remove a notificação.
- Botão "voltar" do Android, puxar para atualizar, tema claro/escuro automático, interface ajustada a qualquer largura de ecrã (testada de 320 a 412 px).

### Quando é que a app fala com o NAS
- **App aberta no ecrã:** sim (Painel em tempo real, listas, ações).
- **App fora do ecrã** (minimizada, ecrã desligado, outra app à frente): ao fim de 3 s a app **fecha a ligação** e não faz pedidos nenhuns. Ao voltar, religa sozinha (chave API) ou com um token temporário de uso único do TrueNAS (palavra-passe; válido 30 min, a palavra-passe nunca é guardada). Como rede de segurança, o Android fecha qualquer ligação que fique aberta 15 s depois de a app sair do ecrã.
- **Notificações desligadas** (o padrão): **nenhum** pedido em segundo plano. Não há tarefa agendada.
- **Notificações ligadas:** o Android faz **um** pedido de alertas (`alert.list`) no intervalo escolhido. Não verifica se a app estiver aberta no ecrã (os alertas já aparecem no sino) nem se o Android tiver as notificações da app bloqueadas.

### Notas sobre as notificações
- Usam o WorkManager do Android (sem serviço permanente). O Android pode atrasar verificações em modo de poupança de bateria. Se quiseres mais pontualidade: Definições → Apps → TrueManager → Bateria → "Sem restrições".
- Exigem ligação segura (WSS). A chave usada em segundo plano fica cifrada no Keystore **sem** biometria, porque não há ninguém para pôr o dedo às 3 da manhã.
- Na primeira verificação, os alertas já existentes ficam registados sem notificar. Só os novos geram notificação.

### Nota sobre SMART
No TrueNAS 25.10+ a API deixou de devolver resultados de testes SMART. A app lança os testes, e o próprio TrueNAS gera **alertas** se um disco falhar (aparecem no cartão do disco e no Painel). Na 25.04, a app mostra o resultado do último teste.

## Compilar
Requer JDK 17+ e Android SDK 35.
```
./gradlew testDebugUnitTest assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```
Ou faz push para o GitHub: o workflow em `.github/workflows/build.yml` compila e publica o APK.

### Assinatura
Põe na raiz do projeto:
- `keystore.properties` com `storeFile`, `storePassword`, `keyAlias` e `keyPassword` (o `storeFile` é relativo a esta pasta);
- o ficheiro da chave (ex.: `release.jks`).

Os dois estão no `.gitignore` e **nunca** vão para o repositório. Sem eles, o build de release sai sem assinatura.
No GitHub, define os segredos `KEYSTORE_BASE64` (`base64 -w0 release.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS` e `KEY_PASSWORD`.

Só APKs assinados com a mesma chave instalam por cima sem apagar os dados.

## Login com impressão digital
Com um login rápido guardado, a app pede a impressão digital (ou o bloqueio do ecrã) logo ao abrir e entra no NAS
usado por último. Se cancelares, ficas no ecrã de login e podes escolher outro NAS. A chave API fica cifrada no
Android Keystore e só é decifrada depois da autenticação.

## Registos das apps
Botão **Registos** nas apps em execução (TrueNAS 25.04, 25.10 e 27): registos do contentor em direto, com escolha do
contentor, últimas 200/1000 linhas, seguir e copiar.

## Ícones
Os ícones da interface são do [Tabler Icons](https://tabler.io/icons) 3.56.0 (licença MIT, texto em `assets/www/licenses/tabler-icons.txt`), embutidos como SVG no `index.html`. Exceção: o ícone dos discos é desenho próprio, porque o Tabler não tem um disco rígido.

## Gestão de VMs
Separador VMs: **Nova VM** (nome, vCPUs, memória, firmware, disco novo ou existente, ISO de instalação com explorador
de ficheiros, rede e ecrã SPICE) e **Gerir** em cada VM: definições (CPU, memória, firmware, arranque automático,
TPM…), dispositivos (adicionar, editar e remover discos, CD-ROM, rede e ecrã), abrir o ecrã no browser, clonar e
eliminar (com opção de apagar os zvols). Funciona em 25.10 e 27 (`vm.*` / `vm.device.*`).

## Painel
Quatro cartões: **CPU** (uso, modelo, núcleos/threads, temperatura, gráfico), **Memória**, **Rede/discos** e **Sistema**
(versão com nome de código, host, uptime, apps/VMs e atalho para atualizações). **Personalizar**: largura de cada cartão
(Pequeno/Largo/Linha inteira), altura (Normal/Alto, o gráfico do CPU cresce), ordem e esconder; **Repor** volta ao padrão.
Guardado no telemóvel, separado por NAS.

## Eliminar apps
Botão do caixote do lixo em cada app (`app.delete`): remover as imagens Docker (por omissão), apagar os ix-volumes (só
aparece se a app os usar) e apagar o **dataset** onde estão as pastas "host path" da app, quando esse dataset é só dela
(`pool.dataset.delete`, recursivo). Não é proposto se for a raiz do pool, se outra app usar pastas lá dentro ou se
estiver partilhado por SMB/NFS. A API do TrueNAS não apaga pastas soltas: essas ficam e são listadas. Tudo o que apaga
dados vem desmarcado e pede que se escreva o nome da app. Apps personalizadas têm "Forçar a remoção".

## Editar apps
Botão **Editar** em cada app. Apps do catálogo: formulário gerado a partir do esquema da versão instalada
(`app.query` com `include_app_schema` + `retrieve_config`), com grupos, campos condicionais (`show_if`), listas e campos
bloqueados (`immutable`). Só as secções alteradas são enviadas (`app.update` → `values`). Apps personalizadas: o Docker
Compose é editado em YAML (`custom_compose_config_string`). Erros de validação do NAS aparecem junto ao campo.
Guardar recria os contentores da app.

## Ficheiros (Dados → Ficheiros)
- Navegar em `/mnt/<pool>`, pesquisar na pasta, ver detalhes, ver texto e imagens (até 2 MB), descarregar (para `Download/TrueManager`), enviar do telemóvel, criar pastas e mudar o dono.
- **Apagar, mudar o nome, mover e copiar** correm como root através de uma **tarefa agendada temporária** do TrueNAS: é criada desligada e sem saída, executada uma vez e apagada logo a seguir (mesmo em caso de erro). Durante esses segundos aparece em Sistema → Tarefas agendadas. Se a app fechar a meio, a tarefa esquecida é removida no login seguinte.
- Os comandos usam `rm -rf --one-file-system`, `mv -n` e `cp -a --reflink=auto`, com os caminhos entre aspas. Recusam pontos de montagem, pastas com datasets lá dentro, `.zfs`, as áreas `ix-*`/sistema e qualquer caminho fora de `/mnt/<pool>/…`. Nunca substituem ficheiros sem perguntar.
- Datasets não se apagam nem movem aqui: o menu leva a Dados → Datasets.
- Apagar pede para escrever **Confirmo**. Dentro de `.zfs/snapshot` tudo é só leitura (útil para recuperar versões antigas).

## Snapshots de segurança
- Antes de apagar, mover, mudar o nome ou substituir, a app cria (opção marcada por omissão) um snapshot `<dataset>@truemanager-AAAAMMDD-HHMMSS`.
- **Limpeza automática no próprio NAS** (Sistema → Snapshots de segurança): uma tarefa agendada nativa, como root, todos os dias às 03:17, apaga os snapshots com esse nome exato e mais de N dias (30 por omissão). Funciona com a app desinstalada. O comando só lista snapshots (`zfs list -t snapshot`), só aceita nomes `@truemanager-` + 8 dígitos + `-` + 6 dígitos e chama `zfs destroy` sem `-r`/`-R`: não pode apagar pools, datasets nem outros snapshots. Snapshots com hold falham sem efeito.
- A app avisa se a tarefa for alterada no NAS e permite repor o comando original. "Limpar agora" faz o mesmo à mão.
- Não ficam registos da app no NAS (a saída da tarefa é descartada). O TrueNAS mantém, como sempre, o seu próprio registo de jobs e auditoria de chamadas.

## Histórico de ações
- Todas as ações destrutivas (ficheiros, datasets, snapshots, apps, VMs, reiniciar/desligar, atualizações, limpeza de snapshots) ficam registadas **só neste telemóvel** (`files/audit/historico.jsonl`), com NAS, utilizador, versões, detalhes, cada passo e o resultado. Ações sem fim registado aparecem como "interrompida".
- Snapshots de segurança que desaparecem (limpeza do NAS ou apagados à mão) ficam anotados no próximo login.
- Nunca é apagado automaticamente. Sistema → Histórico de ações: filtrar, pesquisar, partilhar, guardar em `Download/TrueManager` ou limpar (pede **Confirmo**). Segredos nunca são gravados.

## Registo de diagnóstico
**Sistema → Registo de diagnóstico** (ou o botão no ecrã de login): ligar/desligar, ver, partilhar, guardar em
`Transferências/TrueManager` e limpar. Fica em `files/logs/truemanager.log` (+ `truemanager.old.log`), no máximo ~2 MB.
Regista arranques, motivos de saída do processo (memória, ANR, crash nativo), crashes, ligações ao NAS (só o endereço),
logins (só o método e o resultado), erros de pedidos à API (nome do método e erro, nunca os parâmetros), tarefas
longas, suspensão/retoma da sessão, verificações de alertas em segundo plano e erros de JavaScript.
Chaves, tokens e palavras-passe são substituídos por `***` antes de escrever.
Para procurar problemas: `grep -nE " (E|W)/|Crash|Processo iniciado" truemanager-registo.txt`.

## Estrutura
- `app/src/main/assets/www/index.html`: interface (HTML/JS, sem dependências). Também funciona num browser.
- `NasSocket.kt`: WebSocket (OkHttp) com confiança por impressão digital (TOFU). Coberto por testes em `src/test`.
- `SecureStore.kt`: AES-256-GCM no Android Keystore + BiometricPrompt.
- `NasBridge.kt` / `MainActivity.kt`: ponte JS↔nativo, WebView, insets, botão voltar, links externos, permissão de notificações.
- `AuditLog.kt`: histórico de ações destrutivas, só no telemóvel.
- `NasHttp.kt`: descarregar e enviar ficheiros (`/_download`, `/_upload`) com o mesmo pinning do certificado.
- `AppLog.kt` / `TrueManagerApp.kt`: registo de diagnóstico (rotação, limpeza de segredos, crash handler, partilha por FileProvider).
- `Monitor.kt` / `RpcClient.kt` / `AlertLogic.kt`: verificação periódica de alertas e notificações (testes em `src/test`).

## Limitações
- Gere um NAS de cada vez (podem guardar-se vários logins).
- As operações de ficheiros que o TrueNAS não expõe na API (apagar, mover, mudar o nome, copiar) usam uma tarefa agendada temporária como root; exigem uma conta com permissões de administrador.
- Sem testes num NAS de cada versão para todas as funções: experimenta primeiro em dados sem importância.

## Licença
[MIT](LICENSE) © 2026 ToshGate. Ícones: [Tabler Icons](https://tabler.io/icons) (MIT), ver `app/src/main/assets/www/licenses/tabler-icons.txt`.
