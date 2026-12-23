<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHTempFly

*Fly temporaire et illimité (zones, îles, minijeux) et double saut.*

<img src="https://img.shields.io/badge/Paper-26.3-f2a900?style=for-the-badge" alt="Paper 26.3"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale%20%C2%B7%20Lobby-3aa655?style=for-the-badge" alt="SkyHand Opale · Lobby">

</div>

---

## Présentation

Fly temporaire et illimité (zones, îles, minijeux) et double saut. Depuis la 1.5.0, le double saut (ancien plugin SHDoubleJump) est une partie de SHTempFly : les deux jouent avec le même levier (`allowFlight`), c'est donc un seul code qui décide.

Utilisé sur : **Opale · Lobby** (le lobby ne fait tourner que le double saut : `general.temp-fly: false`).

## Fonctionnement

- Le temps de vol s'écoule chaque seconde selon le monde et la région (multiplicateurs), et s'arrête dans les zones libres, en créatif, en spectateur et pour le fly illimité.
- Tout gain de temps est écrit en base dans la seconde qui suit, hors du fil principal ; la déconnexion, l'arrêt et le rechargement écrivent aussi. Une écriture qui échoue est refaite.
- Les droits `shtempfly.fly.unlimited` et `shtempfly.bypass` sont gardés en mémoire par joueur et relus quand LuckPerms recalcule ses données, au changement de monde ou de zone, à `/shtempfly reload` et à intervalle de sûreté.
- Quand le vol est coupé en l'air (fin du temps, zone interdite, île, combat), le joueur ne subit pas la chute : l'immunité dure tant qu'il tombe et s'arrête au sol, dans l'eau ou sur une échelle.
- Le vol relancé à la sortie d'une zone interdite passe par l'évènement de décollage : un plugin qui refuse le vol à cet instant (combat) garde le joueur au sol.
- La barre de boss et la barre d'action ne sont envoyées que lorsque leur texte change.

## Proposer un vote

- Quand il reste `vote.at-seconds` secondes de vol (60), le joueur reçoit une ligne à cliquer qui ouvre `/vote`, une fois par recharge de temps. Elle ne part que s'il peut voter maintenant (`vote.available` : l'un des placeholders donnés vaut la valeur attendue) et si un vote donne vraiment du vol.
- Le nombre de minutes n'est recopié nulle part : il est lu là où la récompense du vote est réglée, dans la réponse JSON de `vote.source`, au bout du chemin `vote.path`, toutes les `vote.refresh-minutes` minutes et hors du fil principal. Il suit donc un double vote ou un changement de récompense tout seul. Une lecture ratée garde le dernier nombre et se dit une fois dans la console. Sans nombre, rien n'est proposé.
- `%shtempfly_vote%` donne la phrase d'un menu, `%shtempfly_vote_minutes%` le nombre seul.

## Double saut

- **Un seul décideur.** Vol accordé (fly illimité, temps de vol) : `allowFlight` est au vol, le double appui fait décoller et le double saut se met en retrait. Sinon, si le double saut est dû au joueur (monde et région autorisés, survie ou aventure, pas de bypass), il est armé et le double appui fait sauter. Sinon rien : un vol refusé (zone, île, hauteur, combat) reste refusé. Le double saut ne reprend jamais un `allowFlight` qu'il n'a pas posé (créatif, spectateur, autre plugin).
- **Réglages** dans `double-saut.yml` (mêmes clés que l'ancien `config.yml` de SHDoubleJump : `worlds`, `worldguard-zones`, `jump.*`), `enabled: false` par défaut. Au premier démarrage, si `double-saut.yml` manque et que `plugins/SHDoubleJump/config.yml` existe, ses réglages sont repris tels quels dans `double-saut.yml` (`enabled: true`) ; le dossier de l'ancien plugin n'est pas touché.
- **Si SHDoubleJump est encore posé**, le double saut de SHTempFly reste coupé (avertissement dans la console) pour ne pas se battre avec lui.
- **Droits** gardés en mémoire par joueur (comme `shtempfly.bypass`) et relus quand LuckPerms les recalcule. Un nœud refusé (`false`) ne compte plus pour un palier.
- Le double saut passe avant SHCombat : un joueur en combat peut sauter, pas voler. Il se coupe pendant un parcours (`fly.blocked-metadata`), en créatif et en spectateur (`fly.ignored-gamemodes`).
- **Mode lobby** : `general.temp-fly: false` coupe tout le vol temporaire (aucune base `data.db`, aucune minuterie, pas de `/fly` ni de placeholders). Seuls le double saut, `/shtempfly doublejump` et `/shtempfly reload` restent. Lu au démarrage.
- `general.debug: true` écrit le coût du double saut par déplacement toutes les 20 000 mesures.

## Dépendances

- Optionnelles : `LuckPerms`, `WorldGuard`, `PlaceholderAPI`, `SuperiorSkyblock2` (`SHDoubleJump`, ancien plugin fusionné : sa présence coupe le double saut de SHTempFly)

## Commandes

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/fly` | `/tf`, `/tfly` | Active / désactive le fly, ou affiche le temps restant. | — |
| `/shtempfly give\|remove\|set <joueur> <temps>` | `/shtf`, `/flyadmin` | Ajoute, retire ou définit le temps de fly (anciens noms `add`, `take`, aussi sur `/fly` et ses alias). | `shtempfly.admin.give\|remove\|set` |
| `/shtempfly giveall <temps>` | `/shtf`, `/flyadmin` | Ajoute du temps à tous les joueurs (ancien nom `addall`). | `shtempfly.admin.giveall` |
| `/shtempfly check <joueur>` | `/shtf`, `/flyadmin` | Consulte le temps de fly d'un joueur (ancien nom `look`). | `shtempfly.admin.check` |
| `/shtempfly doublejump [joueur]` | `/shtf`, `/flyadmin` | Explique le double saut d'un joueur : monde, régions WorldGuard, sauts permis, bypass, vol accordé, armé ou non (remplace `/shdoublejump info`). | `shtempfly.admin.doublejump` |
| `/shtempfly reload` | `/shtf`, `/flyadmin` | Recharge `config.yml`, `messages.yml` et `double-saut.yml` (un fichier illisible ne change rien). | `shtempfly.admin.reload` |

## Permissions

| Permission | Description | Par défaut |
|---|---|---|
| `shtempfly.fly.unlimited` | Fly illimité, sans timer, avec activation / désactivation. | `false` |
| `shtempfly.fly.others` | Active / désactive le fly d'un autre joueur. | `op` |
| `shtempfly.bypass` | Ignore toutes les restrictions de zone. | `op` |
| `shtempfly.admin` | Toutes les sous-commandes de `/shtempfly` et de `/fly` (parent des nœuds `shtempfly.admin.*`). | `op` |
| `shtempfly.admin.give` | `/shtempfly give` (ancien nom `add`). | `op` |
| `shtempfly.admin.remove` | `/shtempfly remove` (ancien nom `take`). | `op` |
| `shtempfly.admin.set` | `/shtempfly set`. | `op` |
| `shtempfly.admin.giveall` | `/shtempfly giveall` (ancien nom `addall`). | `op` |
| `shtempfly.admin.check` | Seulement `check` (`/tfly check <joueur>`), pour les modérateurs. | `op` |
| `shtempfly.admin.doublejump` | `/shtempfly doublejump`. | `op` |
| `shtempfly.admin.reload` | `/shtempfly reload`. | `op` |
| `shtempfly.doublejump.bypass` | Pas de double saut pour ce joueur (ancien `shdoublejump.bypass`). | `op` |
| `shtempfly.doublejump.infinite` | Sauts en l'air illimités (ancien `shdoublejump.infinite`). | `op` |
| `shtempfly.doublejump.<n>` | Palier : `n` sauts en l'air (entier, le plus grand compte), par exemple `shtempfly.doublejump.2` (ancien `shdoublejump.<n>`). Sans palier, un seul saut en l'air. | `false` |

## Placeholders

| Placeholder | Valeur |
|---|---|
| `%shtempfly_time%` | Temps restant formaté, ou `Infini`. |
| `%shtempfly_time_raw%` | Temps restant en secondes, `-1` si illimité. |
| `%shtempfly_unlimited%`, `%shtempfly_enabled%`, `%shtempfly_flying%`, `%shtempfly_can_fly%` | `true` ou `false` : fly illimité, fly activé, en train de voler, vol autorisé ici. |
| `%shtempfly_zone%` | Mode de la zone : `ALLOW`, `DENY`, `FREE` ou `UNMANAGED`. |
| `%shtempfly_vote%` | Phrase de menu : le vol que donne un vote ; vide s'il n'en donne pas ou s'il n'est pas encore lu. |
| `%shtempfly_vote_minutes%` | Ce nombre de minutes, `0` sinon. |

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/SHTempFly/
├── <a href="src/main/resources/config.yml">config.yml</a>
├── <a href="src/main/resources/double-saut.yml">double-saut.yml</a>
└── <a href="src/main/resources/messages.yml">messages.yml</a>
</pre>

## Compilation

Java 25 et Maven :

```bash
mvn clean package
```

Le jar est généré dans `target/`.

---

<div align="center">

<sub>Développé par <b>Cry_Legende</b> pour le serveur <b>SkyHand</b> · Tous droits réservés</sub>

</div>
