package app.tfdn.lirelle.source.audiobookshelf.testing

/**
 * The Audiobookshelf version an answer was recorded on, as lecteur, on the test server (2026-11-28):
 * `src/test/resources/abs/<folder>/<name>.json`, read with [fixtureBody]. The whole Books list is trimmed to 40
 * items and the authors to 10; the e-mail is replaced and every token taken out.
 *
 * The listening answers (#68) were recorded the same day: `progress-created`, `progress-updated`,
 * `progress-near-end`, `progress-after-sitting`, `local-all-*` and `bookmark-*` are vierge's writes (database only,
 * never saved), the others lecteur's reads. In `listening-stats` every address is 192.0.2.1 and every device id
 * `device-1`.
 *
 * The ebook answers (#69) were recorded on 2026-11-29: `ebook-progress-*`, `progress-h2g2-ebook*` and
 * `progress-h2g2-audio-between` are vierge's writes (database only, never saved), the items and the other
 * `progress-*` lecteur's reads. `progress-esperanto-web-pdf` is lecteur's record of Parlons Espéranto after
 * Audiobookshelf's web PDF reader wrote it, as seen on the device smoke: its page a JSON number.
 */
internal enum class RecordedOn(val folder: String) {
    /** 2.38.0, the latest release. */
    Latest("v2380"),

    /** 2.26.3, the oldest version the app works with. */
    Minimum("v2263"),
}
