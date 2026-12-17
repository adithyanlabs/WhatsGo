# Modifiche rispetto al progetto originale

## 1. Messaggi vocali all'orecchio (sensore di prossimità)
- `data/media/VoiceEarpiece.kt` (nuovo): ascolta il sensore di prossimità mentre un vocale è in
  riproduzione, tiene lo schermo spento (PROXIMITY_SCREEN_OFF_WAKE_LOCK) e instrada l'audio
  sull'auricolare (`setCommunicationDevice` su Android 12+, `MODE_IN_COMMUNICATION` prima).
  Se il telefono non espone un sensore di prossimità, usa il sensore di luce come ripiego
  (un calo netto di luce in una stanza illuminata conta come "vicino").
- `data/media/VoicePlayer.kt`: ora riceve un `Context`, ricrea il `MediaPlayer` con
  `USAGE_VOICE_COMMUNICATION` quando il telefono è all'orecchio e riprende dallo stesso punto;
  quando lo si allontana torna sull'altoparlante. Non interviene con cuffie collegate, durante una
  chiamata, per gli sticker con suono e per i file audio (solo messaggi vocali).
- `di/AppContainer.kt`: `VoicePlayer(appContext)`.
- Test: `VoiceEarpieceTest.kt`.

## 2. Italiano
- `res/values-it/strings.xml`: tutte le 1399 stringhe tradotte (plurali e segnaposto verificati).
- `CallAudioRouter.kt`: nomi "Telefono/Altoparlante/Cuffie" presi dalle risorse.
- `res/xml/locales_config.xml` + `android:localeConfig`: lingua dell'app selezionabile da Android 13.

## Non verificato
Il progetto non è stato compilato né provato su un telefono (nessun SDK Android disponibile qui).
Compila con `./gradlew assembleDebug` e prova i vocali sul Galaxy S20 FE.
