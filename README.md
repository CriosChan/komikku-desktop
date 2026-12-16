# Komikku Desktop

Portage bureau (Linux, Windows et macOS ; x86_64 et arm64) de [Komikku](https://github.com/komikku-app/komikku),
sans émulateur Android et sans serveur HTTP intermédiaire : une seule application JVM avec une interface
Compose Multiplatform (Material 3).

Les extensions Mihon/Tachiyomi tournent sur la JVM grâce à la couche de compatibilité Android de Suwayomi
(`android-compat`, MPL 2.0). Quand le dépôt fournit un `jarUrl` (format `index.pb`/JSON récent, par exemple
Keiyoushi), le JAR est téléchargé et chargé tel quel. Sinon (anciens dépôts `index.min.json`, APK installé à la
main), l'APK est converti en JAR avec dex2jar.

## Architecture

| Module           | Rôle                                                                                                                                                                                   |
| ---------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `android-compat` | Implémentations JVM des API Android utilisées par les extensions (SharedPreferences, WebView via JCEF, `androidx.preference`, QuickJS → Rhino, etc.). Issu de Suwayomi.                |
| `core`           | Réseau (OkHttp, Cloudflare, DoH, proxy), API des sources, gestion des extensions (dépôts, installation, mises à jour, confiance), WebView Chromium chargée à la demande.               |
| `app`            | Application : base SQLite (SQLDelight), bibliothèque, mises à jour, historique, parcourir, recherche globale, migration, lecteur, téléchargements, sauvegardes `.tachibk`, paramètres. |

## Prérequis

- Un JDK 21 ou plus récent pour lancer Gradle. Les toolchains sont téléchargés automatiquement si besoin : JDK 21
  pour compiler, Temurin 25 pour empaqueter (runtime embarqué et lanceur natif ; celui du JDK 21.0.7 plante sur
  les glibc récentes).
- Linux x86_64 ou aarch64. Windows et macOS devraient fonctionner, mais n'ont pas été testés.

## Suivi et synchronisation

- **Traqueurs** : MyAnimeList et AniList (Paramètres → Suivi, puis bouton « Suivi » sur la fiche d'un manga).
  La connexion OAuth se fait dans la WebView intégrée avec les identifiants clients de Komikku. Si elle échoue,
  on peut se connecter dans le navigateur système et coller l'adresse `komikku://…` de redirection.
  La progression est envoyée automatiquement après la lecture.
- **SyncYomi** : Paramètres → Synchronisation, avec le même serveur et la même clé API que Komikku Android.
  Le contenu échangé est une sauvegarde Komikku complète. La fusion reprend celle de Komikku : versions par manga
  et par chapitre, date de modification du favori, catégories par nom. Les champs que l'application ne gère pas
  encore (métadonnées EH, mangas fusionnés, flux, préférences Android) sont conservés tels quels et renvoyés au
  serveur.

## Lancer

```bash
./gradlew :app:run
```

Données : `~/.local/share/KomikkuDesktop` (Linux), `%LOCALAPPDATA%\KomikkuDesktop` (Windows),
`~/Library/Application Support/KomikkuDesktop` (macOS). On peut les déplacer avec `KOMIKKU_DATA_DIR=/chemin ./gradlew :app:run`.

Premier usage : onglet **Parcourir → Dépôts**, ajouter un dépôt d'extensions (URL `index.min.json`). Ensuite,
installer des extensions depuis l'onglet **Extensions**.

## Empaqueter

```bash
./gradlew :app:packageDeb          # .deb
./gradlew :app:packageRpm          # .rpm
./gradlew :app:packageMsi          # Windows (.msi ; packageExe pour un .exe)
./gradlew :app:packageDmg          # macOS
./gradlew :app:packageDistributionForCurrentOS   # tous les formats du système courant
./gradlew :app:packageUberJarForCurrentOS   # jar unique, nécessite un Java 21 installé
```

jpackage ne sait construire que pour le système sur lequel il tourne. Le workflow
`.github/workflows/build.yml` construit donc chaque paquet sur sa machine (Linux x64/arm64 avec Flatpak,
Windows x64). Un tag `v*` publie une release GitHub avec tous les paquets. macOS n'est pas construit par le CI :
`./gradlew :app:packageDmg` sur un Mac.

### Flatpak

```bash
flatpak install --user flathub org.gnome.Platform//51   # une seule fois
flatpak/build.sh                # → build/flatpak/komikku-desktop-<arch>.flatpak
flatpak/build.sh --install      # construit et installe pour l'utilisateur courant
flatpak run app.komikku.KomikkuDesktop
```

Le bundle reprend la distribution Compose (application et Java réduit) avec le runtime GNOME. Il ne demande ni
`flatpak-builder` ni SDK. Points à connaître :

- Les données sont dans `~/.var/app/app.komikku.KomikkuDesktop/data/KomikkuDesktop`. Pour réutiliser celles d'une
  installation native :
  `flatpak override --user --filesystem=~/.local/share/KomikkuDesktop --env=KOMIKKU_DATA_DIR=$HOME/.local/share/KomikkuDesktop app.komikku.KomikkuDesktop`
- Accès fichiers limités à Téléchargements et Documents (sauvegardes, exports). On peut en ajouter avec
  `flatpak override --user --filesystem=…`.
- Chromium tourne avec `--no-sandbox` : son propre bac à sable ne fonctionne pas dans Flatpak, c'est celui de
  Flatpak qui isole l'application.
- Pour Flathub, il faudrait un manifeste qui compile depuis les sources, avec les dépendances Gradle déclarées hors
  ligne. Ce n'est pas encore fait.

### Steam Deck / Steam Frame (gamescope)

1. Installer le bundle Flatpak (`flatpak/build.sh` sur une machine de la même architecture : aarch64 pour le
   Frame, x86_64 pour le Deck) : `flatpak install --user komikku-desktop-<arch>.flatpak`.
2. En mode Bureau, dans Steam : *Ajouter un jeu non-Steam*, choisir Komikku (ou cible `/usr/bin/flatpak`,
   options de lancement `run app.komikku.KomikkuDesktop`).

Sous gamescope (variables `GAMESCOPE_WAYLAND_DISPLAY`, `SteamDeck=1` ou `SteamGamepadUI=1`), l'application :

- ouvre une fenêtre sans bordure qui couvre tout l'écran, sans tenir compte de la taille enregistrée ;
- dessine les dialogues et le sélecteur de fichiers dans la fenêtre principale (pas de fenêtres séparées) ;
- démarre avec une échelle d'interface de 1,25 (1,5 si l'écran fait au moins 1200 px de haut), modifiable dans
  Paramètres → Apparence ;
- active `_JAVA_AWT_WM_NONREPARENTING=1` (lanceur du Flatpak), sans quoi Java place mal la fenêtre.

Pour forcer ce mode ailleurs : `--fullscreen` ou `KOMIKKU_FULLSCREEN=1`. Pour le désactiver : `--windowed` ou
`KOMIKKU_FULLSCREEN=0`, par exemple dans les options de lancement Steam :
`run app.komikku.KomikkuDesktop --windowed`. La fenêtre a le WM_CLASS `komikku-desktop`.

Pour tester sur un PC : `gamescope -W 1920 -H 1080 -- flatpak run app.komikku.KomikkuDesktop`.

Manette : laisser le modèle Steam Input « Manette » (par défaut pour un jeu non-Steam). L'application lit alors la
manette elle-même (voir [Raccourcis](#raccourcis)). Avec un modèle qui envoie des touches clavier, couper
Paramètres → Apparence → Manette native, sinon chaque appui compte double. Correspondances conseillées dans ce
cas : croix → flèches, A → Entrée, B → Échap, X → Maj+Entrée, LB/RB → Page préc./suiv., LT/RT → ←/→.
Sous Steam, A sur un champ texte ouvre le clavier virtuel de Steam.

### arm64

Compose Desktop (Skiko) publie des binaires `linux-arm64`. Le paquet est construit pour l'architecture de la
machine qui lance la commande. Pour obtenir une version arm64, il suffit donc de lancer les mêmes commandes sur
une machine ou un conteneur arm64 (Raspberry Pi 5, Ampere, `docker run --platform linux/arm64`…). Chromium
(JetBrains Runtime + CEF) est téléchargé dans la bonne architecture au premier usage d'une WebView.

## Suivre Komikku et Suwayomi

Une partie du code vient de Komikku (thèmes, modèles de sauvegarde, SyncYomi, traqueurs, schéma de la base) et de
Suwayomi-Server (`android-compat`, API des sources, réseau, chargement des extensions, CEF). Le dossier
`upstream/` indique d'où vient chaque fichier et sur quel commit amont il est aligné :

- `upstream.conf` : dépôts amont et commit de référence ;
- `komikku.map`, `suwayomi.map` : correspondance fichier local ↔ fichier amont, en mode `copy` ou `watch`.

```bash
upstream/sync.py status                     # commits amont pas encore intégrés, par fichier
upstream/sync.py update suwayomi --dry-run  # simulation
upstream/sync.py update suwayomi            # applique, puis met à jour le commit de référence
```

- `copy` : fusion à 3 voies avec `git merge-file`. Nos modifications sont conservées et les conflits sont
  marqués `<<<<<<<` dans le fichier.
- `watch` : code réécrit pour le bureau. Le diff amont est déposé dans `upstream/pending/` pour être porté à la
  main.

Les écrans de Komikku dépendent d'Android et sont réécrits, ils ne sont donc pas suivis.

## Tester une extension sans interface

```bash
./gradlew :core:smoke -PsmokeArgs="/tmp/komikku-smoke eu.kanade.tachiyomi.extension.all.mangadex"
```

Le test ajoute le dépôt par défaut, installe l'extension, puis récupère les populaires, les détails, la liste
des pages et une image.

## Raccourcis

- Général : `Alt+←` ou bouton « précédent » de la souris pour revenir en arrière. `F11` pour le plein écran.
  `Ctrl+F` pour rechercher dans la bibliothèque. `Ctrl+A` pour tout sélectionner.
- Navigation au clavier : les flèches déplacent le focus (encadré en couleur), `Entrée` ou `Espace` valide,
  `Échap` revient en arrière, `Maj+Entrée` ou la touche Menu fait l'action secondaire (menu d'un chapitre,
  sélection d'un manga). Dans un champ texte, `↑`/`↓` en sortent.
- Manette (SDL3, toute manette reconnue par SDL) : croix ou stick gauche pour naviguer, A valide, B revient en
  arrière, X fait l'action secondaire, stick droit fait défiler. Dans le lecteur : LB/RB page précédente/suivante,
  LT/RT comme `←`/`→` (page selon le sens de lecture), Y marque-page, Start menu. Désactivable dans Paramètres → Apparence.
- Lecteur :
  - `←`/`→` ou molette : changer de page.
  - `N`/`P` ou `]`/`[` : chapitre suivant/précédent. `Page préc.`/`Page suiv.` : page.
  - `M` : menu. `B` : marque-page. `F` : plein écran.
  - `Ctrl+G` : aller à une page. `Échap` : quitter.

## Limitations connues

- Seuls MyAnimeList et AniList sont pris en charge comme traqueurs. Les suivis Kitsu, MangaUpdates, etc. sont
  conservés dans les sauvegardes mais ne sont pas synchronisés.
- La WebView intégrée ne gère pas encore les méthodes de saisie (IME) ni les touches mortes.
- La source locale n'est pas encore disponible.
- Les extensions qui dépendent d'API Android non émulées peuvent échouer.
- Cloudflare : on peut utiliser FlareSolverr, ou ouvrir la WebView intégrée. Dans le second cas, les cookies sont
  copiés vers l'application quand on la referme.
- Le DNS over HTTPS et le proxy s'appliquent aux nouveaux clients HTTP. Le plus simple est de redémarrer
  l'application après les avoir modifiés.

## Licences

Code dérivé de Komikku/Mihon : Apache 2.0 (`LICENSE`). Couche `android-compat` et code réseau repris de
Suwayomi : MPL 2.0 (`LICENSE-MPL-2.0-Suwayomi`).
