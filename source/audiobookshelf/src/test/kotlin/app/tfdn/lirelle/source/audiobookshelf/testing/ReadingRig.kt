package app.tfdn.lirelle.source.audiobookshelf.testing

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.source.audiobookshelf.reading.AbsEbookFiles
import app.tfdn.lirelle.source.audiobookshelf.reading.AbsReader
import mockwebserver3.MockWebServer

/** Les Indes noires as recorded on 2.38.0: an EPUB alone, lecteur at 44 %. */
internal const val IndesNoiresId = "8a515631-f823-4154-a134-ba098e7c3d23"

/** Les Indes noires as recorded on 2.26.3. */
internal const val IndesNoiresIdMinimum = "ba4127a3-5ad0-40d5-b470-55a24eda4d95"

/** Parlons Espéranto as recorded on 2.38.0: a PDF of 303 pages, lecteur at page 87. */
internal const val EsperantoId = "095d4c76-059f-4f1e-8a9d-10f8fd9af406"

/** Parlons Espéranto as recorded on 2.26.3. */
internal const val EsperantoIdMinimum = "a1e3d46e-98c6-4324-8827-478cdad4a44c"

/** The Hitchhiker's Guide to the Galaxy as recorded on 2.26.3 ([H2g2Id] on 2.38.0). */
internal const val H2g2IdMinimum = "d4563364-a370-4364-8426-dfca7f69ef1b"

/** Les Indes noires as recorded on [on]. */
internal fun indesNoiresId(on: RecordedOn): String =
    if (on == RecordedOn.Latest) IndesNoiresId else IndesNoiresIdMinimum

/** Parlons Espéranto as recorded on [on]. */
internal fun esperantoId(on: RecordedOn): String = if (on == RecordedOn.Latest) EsperantoId else EsperantoIdMinimum

/** The Hitchhiker's Guide to the Galaxy as recorded on [on]. */
internal fun h2g2Id(on: RecordedOn): String = if (on == RecordedOn.Latest) H2g2Id else H2g2IdMinimum

/** The file id of the primary ebook of the recorded expanded item [name], as recorded on [on]. */
internal fun ebookFileId(name: String, on: RecordedOn = RecordedOn.Latest): FileId =
    AbsEbookFiles.of(expandedItem(name, on)).single().id

/** What reading is made with on the profile's server on [server]: the series' rig and the reader over it. */
internal class ReadingRig(server: MockWebServer) {
    val browse = BrowseRig(server)
    val reader = AbsReader(browse.profileServer)
}
