<p align="center">
  <img src="docs/assets/hive-mind-banner.png" alt="Hive Mind — shared inventory, armor, health, hunger, XP, progress, effects, Ender Chest and respawn" width="800">
</p>

# Hive Mind

> **Estado: candidato beta pré-publicação (`0.1.0-beta`).** O projeto possui testes unitários, GameTests de servidor, Client GameTests e validação automática de idiomas. A publicação manual pelo titular ainda depende da matriz de cliente/multiplayer, screenshots finais e demais pendências de lançamento. Consulte [docs/MANUAL_TEST_CHECKLIST.md](docs/MANUAL_TEST_CHECKLIST.md).

> **Nota visual:** o ícone e a arte de capa do mod são **meramente ilustrativos** do funcionamento compartilhado entre jogadores dentro do jogo.

Hive Mind (anteriormente *One Inventory, Many Regrets*) é um mod Fabric para Minecraft que transforma jogadores do mesmo **hive group** em uma mente coletiva. Um mesmo mundo ou servidor pode manter de **0 a N hive groups** funcionando simultaneamente sem conflito entre eles, e cada pessoa participa de **exatamente um hive group por vez** (por design). Por padrão, jogadores sem equipe entram no hive `default`; equipes do placar (`/team`) criam hive groups separados. Inventário e vários estados de progressão são compartilhados dentro de cada hive, enquanto afinidade e opções de servidor controlam quanto dos efeitos, dano e recursos circula pelos membros do hive.

Este repositório ainda não representa uma versão final estável publicada em uma loja de mods. A versão `0.1.0-beta` nos metadados de build sinaliza o estágio de **beta aberto** (pré-lançamento), enquanto pendências de publicação, testes manuais e matriz de compatibilidade ainda estão sendo concluídos.

## Recursos implementados

- agrupamento automático por equipes vanilla do placar, com um grupo padrão (`world` / `default`) para jogadores sem equipe personalizada;
- gerenciamento visual de Hives inspirado no Simple Voice Chat (tecla `H` ou botão nas configurações): criação/listagem com modos `Aberta`, `Com Senha` (com mascaramento e cooldown contra tentativas repetidas) e `Só Convite`, convites com expiração e limite de envio, confirmações em ações destrutivas (sair, sair como último membro, expulsar, transferir liderança e dissolver) e liderança persistente (mantendo o líder mesmo offline);
- autoridade por Hive e proteção de equipes do servidor: apenas o Líder da Hive ativa ou o Host/OP do servidor vê e edita as regras de compartilhamento; jogadores em equipes `/team` atribuídas por admin (não gerenciadas) não podem sair, criar, entrar nem aceitar convites pela GUI (apenas Host/OP os move), e equipes não gerenciadas ficam ocultas na lista para não-admins;
- inventário, equipamentos, Ender Chest, fome, experiência, receitas, avanços, semente de encantamento e ponto de renascimento compartilhados por Hive;
- saúde, absorção, efeitos, dano ambiental e morte coletiva em afinidade total;
- escalonamento configurável de afinidade, fome e experiência;
- opções para sincronizar ou separar hotbar, mão principal (apenas o item selecionado, exigindo `syncHotbar` ativo e sem propagar estados *in-use* como puxar arco), mão secundária (`syncOffHand`, desabilitada por padrão) e cada slot de armadura;
- compartilhamento configurável de knockback, pérolas do End, portais, abafamento subaquático e sons de criaturas;
- animais domesticados amigáveis entre integrantes do mesmo grupo;
- mensagens de morte próprias e fallback localizado enviado pelo servidor;
- painel no TAB com indicadores de vínculo e botão de apoio voluntário via [Ko-fi](https://ko-fi.com/iakee) na tela de opções e nos menus de Hive;
- resumo de entrada no chat com truncamento de lista longa (com tooltip da lista completa) e cartões tutoriais de boas-vindas (`visitorTutorialToasts`) para novos visitantes;
- comandos de status, listagem e administração das configurações globais ou por Hive (`/hivemind settings hive <id>`).

A suíte automatizada cobre cenários de inventário, combate, efeitos, fome, experiência, progressão, morte, teleporte, sons, persistência e configurações. Isso não substitui testes manuais de cliente, multiplayer real ou compatibilidade com outros mods.

## Screenshots

> **PLACEHOLDER — tela de configurações:** capturar a tela completa com as seções de afinidade, slots, combate e áudio.

> **PLACEHOLDER — HUD/TAB:** capturar o painel TAB com o indicador de grupo e as porcentagens de vínculo.

> **PLACEHOLDER — gameplay:** mostrar dois ou mais jogadores compartilhando inventário ou sofrendo um evento coletivo.

Não publique estes placeholders como imagens finais da página da loja.

## Requisitos e compatibilidade

| Componente | Estado verificado neste checkout |
| --- | --- |
| Minecraft | `26.3` |
| Fabric Loader | `0.20.1` ou superior, conforme o manifesto |
| Fabric API | build testado com `0.166.2+26.3` |
| Java | JDK/JRE `25` |
| Ambiente | código comum e cliente; instalação nos dois lados é a opção recomendada |

O build foi validado isoladamente com Java 25, Minecraft 26.3, Fabric Loader 0.20.1 e Fabric API 0.166.2+26.3. A conexão de clientes sem o mod possui proteções no código (payloads condicionais e texto de fallback), mas **a compatibilidade com cliente vanilla ainda não foi validada manualmente** e não deve ser anunciada como suporte confirmado.

Não há matriz de compatibilidade com outros mods. A implementação usa muitos Mixins em inventário, entidades, combate, progressão e interface; conflitos são possíveis.

## Instalação

1. Faça backup do mundo e dos inventários dos jogadores. O mod altera estado persistente compartilhado e regras de morte.
2. Instale Fabric Loader compatível com Minecraft 26.3.
3. Coloque Fabric API compatível na pasta `mods`.
4. Coloque `hivemind-0.1.0-beta.jar` na pasta `mods`. Não use o arquivo `-sources.jar`.
5. Inicie o jogo/servidor e confira o log por falhas de Mixin ou configuração.

Até que os bloqueios de publicação sejam resolvidos, gere o JAR localmente em vez de redistribuir um artefato deste checkout.

## Uso

Jogadores sem equipe vanilla entram no hive `default`. Para separar hive groups (0 a N simultâneos no mesmo mundo/servidor, 1 hive por jogador), use as equipes do placar, por exemplo:

```mcfunction
/team add red
/team join red PlayerName
```

Mover um jogador entre equipes muda o hive ativo e pode substituir/sincronizar seu estado. Teste primeiro em uma cópia do mundo.

Comandos disponíveis (restritos ao host de Singleplayer/LAN, operadores de servidor dedicado ou console/RCON):

```text
/hivemind status
/hivemind list
/hivemind settings
/hivemind settings <opção> <valor>
/hivemind settings hive <id>
/hivemind settings hive <id> <opção> <valor>
/hivemind settings hive <id> inherit
/hivemind settings reload
/hivemind cleanup dry-run [dias]
/hivemind cleanup confirm [dias]
```

Todos os subcomandos (`/hivemind status`, `list`, `settings` e `cleanup`) são restritos ao host de Singleplayer/LAN, jogadores com OP em servidor dedicado ou console/RCON; visitantes em LAN (mesmo com cheats habilitados) e integrantes sem OP não têm acesso aos comandos nem recebem o cartão tutorial de comandos ao entrar. `/hivemind settings hive <id>` aceita `default`, `<nomeDaEquipe>` ou `"team:<nomeDaEquipe>"` para auditar ou ajustar regras de uma Hive específica (e `inherit` remove a personalização para voltar a herdar o config global). A grade também pode ser alterada por `/hivemind settings [hive <id>] slots ...`. `cleanup dry-run` lista Hives de equipes removidas/órfãs, Hives vazias inativas e estados pessoais obsoletos elegíveis sem modificar o save; `cleanup confirm` força um save e cria primeiro `backups/hivemind-cleanup-<timestamp>.zip`, abortando o expurgo se o backup falhar.

## Configuração e Gerenciamento de Hives

O arquivo padrão do servidor fica em `config/hivemind.properties`. No mundo/servidor, pressione **`H`** (configurável em Controles) ou abra **Opções → Hive Mind** para acessar o gerenciamento de Hives:

- **Hive global (`default`):** Hive compartilhada padrão, nomeada a partir do mundo quando `defaultHiveName` fica vazio. `defaultHiveJoinMode` controla somente logins novos (`everyone`, `selected` ou `nobody`); mudar para `nobody`/`selected` não retira membros já anexados.
- **Hives personalizadas (gerenciadas pela GUI):** jogadores podem criar uma Hive (`Aberta`, `Com Senha` ou `Só Convite`), entrar diretamente, enviar pedido de entrada ou aceitar convites. Por padrão, só o Líder aprova pedidos e envia convites (`invitePermission=leader_only`), embora cada Hive possa optar por `any_member` ou `admin_only`. O Líder pode transferir liderança, expulsar membros, alterar privacidade/senha ou dissolver a Hive.
- **Modo solo:** quando `allowNoHive=true`, sair para solo apaga inventário pessoal, slots pessoais, Ender Chest, XP e spawn de cama antes do respawn. Um jogador solo colocado em `/team` por admin e depois removido volta para a Hive global mesmo se o modo padrão for `nobody`.
- **Equipes `/team` atribuídas por admin (não gerenciadas):** equipes criadas externamente via `/team` não são gerenciadas pela GUI. Quem está em uma equipe não gerenciada **não** pode sair, criar Hive, entrar em outra Hive nem aceitar convites pela interface (o botão de sair fica bloqueado; apenas o Host/OP move esse jogador), e equipes não gerenciadas ficam ocultas na lista para não-admins.
- **Autoridade de regras de compartilhamento:** cada Hive possui sua própria configuração (`HiveSettings`). Jogadores que **não** são Líder da Hive nem Host/OP não veem nem alteram as regras de compartilhamento (veem apenas o gerenciador de Hives e apoio Ko-fi). Host/OP (incluindo console/RCON) também pode auditar e ajustar regras do `world` e de qualquer Hive customizada via `/hivemind settings` e `/hivemind settings hive <id>`.

<https://ko-fi.com/iakee> — link de apoio voluntário disponível também nos menus in-game e metadados (`Mod Menu`).

| Chave | Padrão | Função resumida |
| --- | ---: | --- |
| `affinity` | `100` | intensidade do vínculo, de 0 a 100% |
| `visitorTutorialToasts` | `true` | exibe 4 cartões tutoriais de boas-vindas ao entrar no mundo/servidor |
| `defaultHiveName` | vazio | nome base da Hive global; vazio usa o nome do mundo |
| `defaultHiveJoinMode` | `everyone` | adesão de novos logins à Hive global (`everyone`, `selected`, `nobody`) |
| `defaultHiveMembers` | vazio | nomes/UUIDs autorizados quando o modo é `selected` |
| `allowNoHive` | `true` | permite sair para o modo solo destrutivo |
| `invitePermission` | `leader_only` | quem convida/aprova (`leader_only`, `any_member`, `admin_only`) |
| `hungerWeight` | `1.0` | peso da fome compartilhada |
| `xpWeight` | `1.0` | peso da experiência compartilhada |
| `sharedKnockback` | `true` | compartilha knockback |
| `sharedEnderPearl` | `true` | compartilha teleporte por pérola |
| `sharedPortals` | `true` | compartilha portais |
| `underwaterMuffle` | `true` | sincroniza o abafamento subaquático |
| `sharedMobSounds` | `true` | replica sons de criaturas para o grupo |
| `sharedMobSoundFilter` | `all` | filtra canais propagados (`all`, `hostile`, `neutral`, `none`) |
| `sharedMobSoundVolume` | `100` | escala de volume (`0`–`100%`) dos sons replicados antes da Afinidade |
| `friendlyPets` | `true` | evita hostilidade entre pets aliados |
| `excludeCreativeFromDeath` | `true` | exclui criativos da cascata de morte |
| `wipeCreativeInventoryOnDeath` | `true` | controla limpeza de inventário criativo na morte coletiva |
| `randomDeathLoot` | `true` | sorteia entre os mortos o local dos drops da morte coletiva |
| `lavaDamageMode` | `1x` | controla dano de lava com múltiplos membros (`1x` cap ou `nx` multiplicativo) |
| `underwaterBreathMode` | `1x` | controla gasto de fôlego subaquático com múltiplos membros (`1x` cap ou `nx` multiplicativo) |
| `dotDamageMode` | `1x` | controla danos contínuos (fogo, poison, wither, congelamento, cacto, bagas, bafo do dragão) entre múltiplos membros (`1x` cap ou `nx` multiplicativo) |
| `comunism` | `false` | ativa a regra coletiva de fome; a cópia humorística ainda depende de `humorousDeathMessages` |
| `humorousDeathMessages` | `false` | setting somente de arquivo; libera as mensagens `death.hivemind.comunism.*` (não aparece em GUI/comandos) |
| `syncEffects` | `true` | sincroniza efeitos de status com duração entre os membros do grupo |
| `syncHotbar` | `true` | sincroniza os 9 slots da hotbar, independente de onde o cursor de cada membro aponta |
| `syncedInventorySlots` | `0-35` | máscara/lista dos slots compartilhados (`all`, `none`, `hotbar`, `main` ou faixas como `0-8,12`) |
| `syncMainHand` | `false` | requer todos os 9 slots `0-8` compartilhados; sincroniza a seleção, sem propagar estados *in-use* |
| `syncOffHand` | `false` | sincroniza a mão secundária |
| `syncHelmet` | `true` | sincroniza capacete |
| `syncChestplate` | `true` | sincroniza peitoral |
| `syncLeggings` | `true` | sincroniza calças |
| `syncBoots` | `true` | sincroniza botas |
| `sharedStorage` | `false` | abre baús, barris, Ender Chest, Shulker Box, funis e ejetores remotamente para todo o hive com sync anti-duplicação |

> **Observação sobre slots em runtime:** itens pessoais nunca ficam ocultos quando um slot passa a ser compartilhado: eles são dropados aos pés do jogador, imediatamente ou no próximo login se ele estiver offline. Ao liberar slots compartilhados, o item compartilhado atual também é dropado antes de restaurar o armazenamento individual. `syncMainHand` só fica efetivo com os 9 slots da hotbar compartilhados; desligá-lo não dropa itens, pois altera apenas o cursor selecionado.

### Efeitos replicados em afinidade parcial (`0% < affinity < 100%`)

Quando a afinidade está entre `1%` e `99%`, efeitos puramente numéricos/periódicos (como Velocidade, Força, Veneno, Absorção e Vida Extra) escalam por duração ou valor numérico, enquanto efeitos mecânicos/binários vanilla são transmitidos aos colegas usando efeitos replicados dedicados do próprio mod com duração integral e intensidade proporcional à afinidade:

| Efeito original | Efeito replicado (`hivemind:*`) | Comportamento parcial |
| --- | --- | --- |
| Invisibilidade | `translucency` (Translucidez) | reduz o raio de detecção de mobs e aplica semitransparência visual proporcionalmente à afinidade |
| Visão Noturna | `twilight_vision` (Visão Crepuscular) | clareia parcialmente a iluminação e névoa proporcionalmente à afinidade |
| Respiração Aquática | `aquatic_respiration` (Respiração Aquática Parcial) | preserva o fôlego com chance igual à afinidade a cada tick |
| Queda Lenta | `cushioned_fall` (Queda Amortecida) | interpola a gravidade de queda e reduz dano de queda pela afinidade |
| Brilho | `faint_glow` (Brilho Tênue) | pulsa o contorno brilhante em cadência proporcional à afinidade |
| Resistência ao Fogo | `ember_ward` (Proteção Térmica) | reduz dano de fogo/lava e expande visibilidade na lava pela afinidade |
| Levitação | `partial_levitation` (Flutuação Parcial) | aplica empuxo vertical parcial e reduz dano de queda pela afinidade |
| Graça do Golfinho | `fluid_grace` (Graça Fluida) | acelera o nado proporcionalmente à afinidade |
| Poder do Conduto | `conduit_echo` (Eco do Conduto) | combina preservação de ar, visão subaquática e mineração parcial |
| Fôlego de Náutilo | `nautilus_echo` (Fôlego de Náutilo Parcial) | preserva o ar submerso com chance igual à afinidade |

Para efeitos numéricos/de atributo (`Speed`, `Slowness`, `Haste`, `Mining Fatigue`, `Strength`, `Weakness`, `Jump Boost`, `Resistance`, `Luck`, `Unluck`), o mod aplica interpolação **grosso + fino (5:1)**: cada nível vanilla equivale a **5 níveis** da contraparte fracionária (`fast_walking`, `heavy_step`, `nimble_hands`, `weary_hands`, `might_surge`, `feeble_grip`, `spring_step`, `warding_aura`, `minor_fortune`, `minor_jinx`). Por exemplo, `Speed II` a `60%` de afinidade gera `Speed I` (ajuste grosso) + `Fast Walking I` (ajuste fino, total `+24%`); a cada `5` níveis finos acumulados ocorre a promoção automática para `1` nível completo do efeito original. Abaixo de `1` unidade fina, o nível fino I acumula duração escalada.

Efeitos de outros mods ou não mapeados utilizam fallback determinístico de escala de duração (`duração × afinidade`) com acumulador de resto fracionário e amplificador preservado. Ao alterar a afinidade para `100%` ou `0%`, desativar `syncEffects` ou sair do grupo, os efeitos replicados próprios do mod são removidos. Ao desligar `syncEffects`, buffs vanilla já ativos não são apagados à força: expiram naturalmente.

## Build e testes para contribuidores

Pré-requisitos: Git e JDK 25. Confirme que o Gradle está usando Java 25; ter apenas uma toolchain configurada não basta, pois a versão atual do Fabric Loom já exige que o próprio Gradle rode em Java 25.

No Windows:

```powershell
$env:JAVA_HOME = 'C:\caminho\para\jdk-25'
./gradlew.bat build
```

Linux/macOS:

```bash
export JAVA_HOME=/caminho/para/jdk-25
./gradlew build
```

O task `build` executa os testes unitários e os GameTests de servidor configurados. O Client GameTest possui task própria porque abre o cliente gráfico:

```text
node scripts/validate-translations.mjs --strict-all
./gradlew test
./gradlew runGameTest
./gradlew runClientGameTest
```

No Linux, o CI executa o último comando com `xvfb-run` e renderização por software. O teste de cliente abre `HiveMindSettingsScreen` em 640×360, verifica título narrável, acoplamento dos controles (`syncHotbar`/`MainHand`, `excludeCreative`/`wipeCreative`, `sharedMobSounds`/filtro/volume, `sharedCaveSounds`, `syncAdvancements`, `visitorTutorialToasts`), largura dos rótulos, rolagem, rodapé, `InBedChatScreen` e defaults seguros de estado do cliente; capturas visuais de UI/chat/toasts e HUD podem ser geradas sob demanda via `scripts/capture-ui-screenshots.ps1` ou variáveis `HIVEMIND_UI_SCREENSHOTS_DIR` / `HIVEMIND_HUD_SCREENSHOTS_DIR`. Ele complementa os testes unitários e não substitui o roteiro manual de tela, HUD, TAB, áudio e multiplayer em [docs/MANUAL_TEST_CHECKLIST.md](docs/MANUAL_TEST_CHECKLIST.md).

Artefatos esperados:

```text
build/libs/hivemind-0.1.0-beta.jar
build/libs/hivemind-0.1.0-beta-sources.jar
```

## Solução de problemas

### “Dependency requires at least JVM runtime version 25”

O Gradle foi iniciado com Java 21 ou anterior. Aponte `JAVA_HOME` para um JDK 25 e repita o build.

### Falha de Mixin ao iniciar

Confirme exatamente as versões da tabela acima e teste sem outros mods além de Fabric API. Depois reintroduza os demais mods um a um para identificar o conflito.

### Configuração não muda em servidor dedicado

Alterações feitas na tela de opções a partir do menu principal aplicam-se apenas aos padrões locais de mundos Singleplayer/LAN que você hospedar. Para alterar um servidor dedicado, use `/hivemind settings` (ou `/hivemind settings hive <id>`) como operador/console/RCON, ou edite `config/hivemind.properties` e execute `/hivemind settings reload`. Jogadores sem OP não têm acesso aos comandos nem às regras de `world`.

Se a carga inicial de `hivemind.properties` detectar conteúdo corrompido e existir um `.bak` válido, o mod recupera o último backup e restaura o arquivo principal. Um reload inválido durante a execução preserva a configuração ativa.

### Cliente desconectado ao entrar

Hive Mind exige o mod nos dois lados. O handshake de protocolo desconecta clientes vanilla, clientes sem Hive Mind e versões com protocolo incompatível antes do login completo, exibindo o motivo e as versões esperada/recebida quando disponíveis.

### Itens mudaram ou foram dropados após desligar `sync*` ou trocar de equipe

Ao desativar `syncHotbar`, `syncOffHand` ou slots de armadura em runtime, o mod dropa no chão os itens atualmente compartilhados daqueles slots antes de reativar o armazenamento individual por jogador. Desativar apenas `syncMainHand` (enquanto `syncHotbar` continua ativo) não dropa itens, pois os 9 slots da hotbar permanecem compartilhados — cada membro apenas volta a apontar o cursor da hotbar de forma independente. Ao trocar de equipe (`/team`), o inventário compartilhado anterior permanece no hive de origem e o jogador passa a usar o estado do hive de destino (e qualquer munição reservada em *draw* é devolvida ao hive anterior).

### Texto em inglês em outro idioma

Releases incluem `en_us` e `pt_br` como idiomas oficialmente suportados e também empacotam 143 rascunhos experimentais não revisados. Esses rascunhos podem conter terminologia antiga ou fallback em inglês; a política e o processo de contribuição estão em [TRANSLATIONS.md](TRANSLATIONS.md).

## Limitações conhecidas

- cada jogador participa de apenas um hive group por vez (por design, via vínculo único de equipe no placar ou `default`), enquanto um mundo/servidor suporta de 0 a N hive groups simultâneos;
- a cobertura automatizada de cliente valida UI, HUD, TAB, áudio subaquático e um par remoto dedicado; percepção em hardware real, dois clientes gráficos simultâneos e variações visuais finais ainda exigem validação manual;
- clientes vanilla e combinações com outros mods ainda não foram validados;
- os 143 rascunhos de idioma experimentais são distribuídos com o mesmo esquema de `431` chaves, mas continuam não revisados e podem exibir fallback em inglês ou terminologia pré-rename;
- hive groups e inventários pessoais persistidos não são expurgados automaticamente (o expurgo é manual via `/hivemind cleanup dry-run|confirm`);
- ainda faltam screenshots finais; publicação e páginas de loja são etapas manuais do titular, com notas candidatas em `CHANGELOG.md`.

## Roadmap resumido

1. Executar a matriz manual de cliente, áudio e multiplayer real ([docs/MANUAL_TEST_CHECKLIST.md](docs/MANUAL_TEST_CHECKLIST.md)) e validar o handshake com cliente vanilla; a matriz com outros mods foi dispensada na v1.
2. Obter revisão humana antes de promover qualquer idioma experimental.
3. Produzir screenshots finais e testar a instalação limpa antes da publicação manual; lockfile, verificação SHA-256, wrapper e Actions do CI já estão fixados.

## Contribuição

Antes de enviar uma alteração:

1. abra uma issue ou descreva claramente o problema e o cenário;
2. mantenha mudanças focadas e preserve compatibilidade de saves;
3. execute `./gradlew build` com Java 25;
4. inclua GameTests para comportamento de servidor e Client GameTests para fluxos visuais automatizáveis;
5. atualize documentação e traduções afetadas e rode `node scripts/validate-translations.mjs`.

Código-fonte: <https://github.com/IaKee/hive-mind>

## Créditos

- autoria do mod e histórico do repositório: Giordano Souza (`iakee`);
- Fabric Loader, Fabric API, Fabric Loom, Gradle e Minecraft pertencem aos respectivos projetos e titulares;
- traduções adicionais só devem ser creditadas após revisão e procedência confirmada; consulte [TRANSLATIONS.md](TRANSLATIONS.md).

## Licença

O código e o conteúdo original de titularidade do projeto estão disponíveis sob a [MIT License](LICENSE), copyright 2025–2026 Giordano Souza (`iakee`). O manifesto Fabric foi alinhado para `MIT`.

Essa declaração não relicencia componentes de terceiros. Os scripts e o wrapper Gradle mantêm os avisos Apache-2.0 presentes nos próprios arquivos. As 143 traduções experimentais são empacotadas como rascunhos não revisados, sem alegação de tradução humana. O inventário de exceções está em [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), também incluído no artefato.

## Checklist de publicação

- [x] Build reproduzido localmente com Java 25.
- [x] 95 GameTests de servidor, 68 testes JUnit (23 classes) e Client GameTests (UI/escalas/teclado/narração, HUD/TAB/áudio subaquático ao vivo e multiplayer dedicado com par remoto) aprovados.
- [x] README de pré-publicação criado e atualizado.
- [x] `LICENSE` e `fabric.mod.json` alinhados para MIT no conteúdo próprio.
- [x] URL do código-fonte verificada.
- [x] Empacotar os 143 rascunhos experimentais junto de `en_us`/`pt_br`; validar os 145 JSONs, 431 chaves e placeholders no CI.
- [x] Registrar escopo da MIT e avisos de terceiros.
- [x] Adicionar testes unitários e Client GameTest em CI/Xvfb.
- [x] Assets gráficos próprios/editados manualmente confirmados sem atribuição pendente a terceiros (ícone meramente ilustrativo).
- [ ] Executar e registrar o roteiro manual de cliente/multiplayer real.
- [ ] Validar o handshake com cliente sem mod; matriz com outros mods dispensada na v1 e incompatibilidades serão registradas conforme relatos.
- [x] Corrigir ou remover a homepage sem DNS (substituída pelo repositório no GitHub em `fabric.mod.json`).
- [ ] Criar screenshots finais para a página da loja.
- [x] Criar changelog, notas de versão e política de suporte.
- [x] Fixar dependências de build reproduzíveis e revisar supply chain (`gradle.lockfile`, verification metadata SHA-256, checksum do wrapper e Actions por commit SHA).
- [ ] Testar instalação limpa do JAR já gerado e inspecionado (`hivemind-0.1.0-beta.jar`).
- [ ] Etapa manual do titular: publicar somente após revisão deste checklist.
