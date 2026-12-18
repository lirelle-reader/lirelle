package app.tfdn.lirelle.core.downloads.engine

import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.model.TextName
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.network.ApiResult

/**
 * The files of one format of a book.
 *
 * @property fileId the file of the text, for the text and the narration; null for an audiobook.
 * @property version what the server calls the format's content: the file's content version, or the audiobook
 *   manifest's content version.
 * @property textName what the text is named by, from its file's format; of no use to the other formats.
 * @property expectedBytes about what the files take together, when the server says no size for each of them:
 *   for a text made of pages, the size of the file they are drawn from. Null for a plan whose files say
 *   their own.
 */
data class FormatPlan(
    val fileId: FileId?,
    val version: String?,
    val files: List<PlannedFile>,
    val textName: TextName = TextName.Text,
    val expectedBytes: Long? = null,
)

/**
 * What a plan is asked for, which says where what it learns besides the files goes: a [Download] keeps it with
 * the book; a [Check] and an [Update] are of a format the device has whole, and leave what that copy opens with
 * as it is, the update putting the newer beside it until its files take the place of the kept ones.
 */
enum class PlanFor { Download, Check, Update }

/** Says what a format of a book is made of. */
fun interface FormatPlans {
    suspend fun plan(bookId: BookId, format: DownloadFormat, purpose: PlanFor): ApiResult<FormatPlan>
}

/** The plan of a download. */
suspend fun FormatPlans.plan(bookId: BookId, format: DownloadFormat): ApiResult<FormatPlan> =
    plan(bookId, format, PlanFor.Download)
