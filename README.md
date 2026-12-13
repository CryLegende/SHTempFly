<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHTempFly

*Gestion du fly temporaire et illimité (zones, îles, minijeux).*

<img src="https://img.shields.io/badge/Paper-26.3-f2a900?style=for-the-badge" alt="Paper 26.3"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale-3aa655?style=for-the-badge" alt="SkyHand Opale">

</div>

---

## Présentation

Gestion du fly temporaire et illimité (zones, îles, minijeux).

Utilisé sur : **Opale**.

## Dépendances

- Optionnelles : `WorldGuard`, `PlaceholderAPI`, `SuperiorSkyblock2`

## Commandes

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/fly` | `/tf`, `/tfly` | Active / désactive le fly, ou affiche le temps restant. | — |
| `/shtempfly give\|remove\|set <joueur> <temps>` | `/shtf`, `/flyadmin` | Ajoute, retire ou définit le temps de fly (anciens noms `add`, `take`, aussi sur `/fly` et ses alias). | `shtempfly.admin.give\|remove\|set` |
| `/shtempfly giveall <temps>` | `/shtf`, `/flyadmin` | Ajoute du temps à tous les joueurs (ancien nom `addall`). | `shtempfly.admin.giveall` |
| `/shtempfly check <joueur>` | `/shtf`, `/flyadmin` | Consulte le temps de fly d'un joueur (ancien nom `look`). | `shtempfly.admin.check` |
| `/shtempfly reload` | `/shtf`, `/flyadmin` | Recharge `config.yml` et `messages.yml` (un fichier illisible ne change rien). | `shtempfly.admin.reload` |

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
| `shtempfly.admin.reload` | `/shtempfly reload`. | `op` |

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/SHTempFly/
├── <a href="src/main/resources/config.yml">config.yml</a>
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
