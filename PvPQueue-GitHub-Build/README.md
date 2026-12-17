# PvPQueue – Paper Plugin (Quellprojekt)

Dieses Projekt enthält den Java-Quellcode und wird mit Maven zu `PvPQueue.jar` gebaut.
Es ist gegen Paper API 26.3 (Java 25) kompiliert und nutzt nur stabile Bukkit/Paper-Grundfunktionen.
Für eine neuere Paper-Version kann die API-Version in `pom.xml` bei Bedarf angepasst werden.

## Bauen
Benötigt Java 21+ und Maven:
```bash
mvn clean package
```
Die JAR liegt danach in `target/PvPQueue.jar`.

## Installation
1. `PvPQueue.jar` in den `plugins`-Ordner deines Paper-Servers hochladen.
2. Server vollständig neu starten.
3. Ingame als OP/Admin die Arena-Positionen setzen:
   - `/pvp setlobby`
   - `/pvp setspawn1`
   - `/pvp setspawn2`
4. Das gewünschte Kit ins Inventar und die Rüstung anziehen, dann `/pvp setkit`.
5. Spieler treten mit `/pvp join` bei; mit `/pvp leave` verlassen sie die Warteschlange.

## Wichtige Hinweise
- Die Queue ist eine einfache FIFO-1v1-Queue und unterstützt jeweils ein aktives Match-Paar pro Plugin-Instanz.
- Spieler-Inventar, Rüstung, Offhand, XP, Level, Hunger, Leben, Spielmodus und Position werden vor dem Match auf Platte gesichert.
- Bei normalem Tod und Disconnect wird die Wiederherstellung angestoßen; bei Serverabsturz bleibt der Backup-Datensatz für den nächsten Login erhalten.
- Vor dem Live-Einsatz bitte auf einem Testserver testen und ein vollständiges Server-Backup machen.
- Dies ist ein Startprojekt, kein bereits getestetes fertiges Binary. Die JAR muss mit Maven gebaut werden.


## GitHub Actions build (Paper 26.3)
1. Create a new GitHub repository.
2. Upload the complete contents of this folder, including the hidden `.github` folder.
3. Open the repository's **Actions** tab.
4. Select **Build PvPQueue** and wait for the workflow to finish successfully.
5. Open the completed workflow run, find **Artifacts**, and download `PvPQueue`.
6. Extract `PvPQueue.jar` and upload it to MineKeep's `plugins` folder, then restart.

The workflow uses Java 25 and the Paper 26.3 API dependency range documented by PaperMC.
