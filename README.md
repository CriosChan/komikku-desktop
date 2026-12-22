# Komikku Desktop

Version bureau (Linux, Windows et macOS ; x86_64 et arm64) de [Komikku](https://github.com/komikku-app/komikku),
sans émulateur Android : une seule application JVM.

Komikku est compilé **tel quel** depuis le sous-module `komikku/`. Seul ce qui dépend vraiment d'Android est
traduit, dans `translation/` (voir [translation/README.md](translation/README.md)). L'interface est donc celle de
Komikku, avec les mêmes écrans et les mêmes fonctionnalités.

Les extensions Mihon/Tachiyomi tournent sur la JVM. Quand le dépôt fournit un `jarUrl`, le JAR est chargé tel quel.
Sinon, l'APK est converti en JAR avec dex2jar, puis corrigé pour passer la vérification de la JVM (constructeurs
retirés par R8, frames).

## Architecture

| Dossier          | Rôle                                                                                                        |
| ---------------- | ----------------------------------------------------------------------------------------------------------- |
| `komikku/`       | Sous-module git de Komikku, jamais modifié.                                                                  |
| `translation/`   | Fichiers de build des modules Komikku, overrides et patchs pour le bureau, shell bureau (fenêtre, extensions, WebView, manette…). |
| `android-compat` | Implémentations JVM des API Android (Context, SharedPreferences, Bitmap sur Java2D, réseau…). Issu de Suwayomi (MPL 2.0). |
| `compose-compat` | API Compose Android absentes de Compose Multiplatform.                                                      |
| `flatpak/`       | Construction du bundle Flatpak.                                                                             |
| `upstream/`      | Suivi de `android-compat` par rapport à Suwayomi-Server.                                                     |

## Prérequis

- Un JDK 21 ou plus récent pour lancer Gradle. Les toolchains sont téléchargés automatiquement si besoin : JDK 21
  pour compiler, Temurin 25 pour empaqueter.
- Le sous-module : `git submodule update --init`.
- Linux x86_64 ou aarch64. Windows et macOS devraient fonctionner, mais n'ont pas été testés.

## Lancer

```bash
./gradlew :komikku-app:run
```

Données : `~/.local/share/Komikku` (Linux), `%LOCALAPPDATA%\Komikku` (Windows),
`~/Library/Application Support/Komikku` (macOS). Journaux dans `logs/komikku.log`.

Au premier lancement, si des données de l'ancienne version de Komikku Desktop sont trouvées, l'application propose
d'importer leur dernière sauvegarde.

## Empaqueter

```bash
./gradlew :komikku-app:packageDeb          # .deb
./gradlew :komikku-app:packageRpm          # .rpm
./gradlew :komikku-app:packageMsi          # Windows (.msi ; packageExe pour un .exe)
./gradlew :komikku-app:packageDmg          # macOS
./gradlew :komikku-app:packageDistributionForCurrentOS   # tous les formats du système courant
```

jpackage ne sait construire que pour le système sur lequel il tourne. Le workflow `.github/workflows/build.yml`
construit donc chaque paquet sur sa machine (Linux x64/arm64 avec Flatpak, Windows x64).

### Flatpak

```bash
flatpak install --user flathub org.gnome.Platform//51   # une seule fois
flatpak/build.sh                # → build/flatpak/komikku-desktop-<arch>.flatpak
flatpak run app.komikku.KomikkuDesktop
```

Le bundle reprend la distribution Compose (application et Java réduit) avec le runtime GNOME. Il ne demande ni
`flatpak-builder` ni SDK.

### Steam Deck / Steam Frame (gamescope)

Sous gamescope (variables `GAMESCOPE_WAYLAND_DISPLAY`, `SteamDeck=1` ou `SteamGamepadUI=1`), la fenêtre est sans
bordure et couvre tout l'écran. Sinon, gamescope agrandirait la fenêtre de 1280×860 en gardant ses proportions, avec
des bandes noires sur les côtés. Pour forcer ce mode ailleurs : `--fullscreen` ou `KOMIKKU_FULLSCREEN=1` ; pour le
couper : `--windowed` ou `KOMIKKU_FULLSCREEN=0`. La fenêtre a le WM_CLASS `komikku-desktop`.

### arm64

Le paquet est construit pour l'architecture de la machine qui lance la commande. Pour une version arm64, il suffit
de lancer les mêmes commandes sur une machine ou un conteneur arm64.

## Clavier et manette

- Les flèches déplacent le focus (encadré en couleur), `Entrée` valide, `Échap` revient en arrière, `F5`
  actualise l'écran.
- Lecteur : `←`/`→` (selon le sens de lecture), `↑`/`↓`, `Page préc.`/`Page suiv.` et `Espace` changent de page ;
  `N`/`P` chapitre suivant/précédent ; `M` ou `Entrée` menu ; `Échap` quitte.
- Manette (SDL3) : croix ou stick gauche pour naviguer, A valide, B revient en arrière, X action secondaire,
  L1/R1 (LB/RB) = flèches gauche/droite (pages selon le sens de lecture), L2/R2 (LT/RT) page précédente/suivante,
  Start menu du lecteur. À couper dans Paramètres → Avancé si Steam Input envoie
  déjà des touches clavier.

## Suivre Komikku et Suwayomi

Komikku : mettre à jour le sous-module, puis corriger les overrides et patchs dont l'original a changé.

`android-compat` vient de Suwayomi-Server :

```bash
upstream/sync.py status suwayomi             # commits amont pas encore intégrés
upstream/sync.py update suwayomi --dry-run   # simulation
upstream/sync.py update suwayomi             # fusion à 3 voies, nos modifications sont conservées
```

## Licences

Komikku/Mihon : Apache 2.0 (`LICENSE`). `android-compat` : MPL 2.0 (`LICENSE-MPL-2.0-Suwayomi`).
