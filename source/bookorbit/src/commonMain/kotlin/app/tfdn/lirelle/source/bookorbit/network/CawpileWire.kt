package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.core.library.model.CawpileRating
import app.tfdn.lirelle.core.library.model.CawpileScores
import app.tfdn.lirelle.core.library.model.CawpileVariant
import app.tfdn.lirelle.core.library.model.cawpileScore
import kotlinx.serialization.Serializable

private const val VariantFiction = "fiction"
private const val VariantNonFiction = "nonfiction"

@Serializable
internal data class CawpileScoresDto(
    val c: Int,
    val a: Int,
    val w: Int,
    val p: Int,
    val i: Int,
    val l: Int,
    val e: Int,
)

@Serializable
internal data class CawpileRatingDto(
    val variant: String,
    val scores: CawpileScoresDto,
    val score: Double? = null,
)

@Serializable
internal data class SaveCawpileRequestDto(
    val variant: String,
    val scores: CawpileScoresDto,
)

internal fun CawpileRatingDto.toModel(): CawpileRating? {
    val parsedVariant = when (variant) {
        VariantFiction -> CawpileVariant.Fiction
        VariantNonFiction -> CawpileVariant.NonFiction
        else -> return null
    }
    val modelScores = CawpileScores(
        c = scores.c,
        a = scores.a,
        w = scores.w,
        p = scores.p,
        i = scores.i,
        l = scores.l,
        e = scores.e,
    )
    if (!modelScores.isValid()) return null
    return CawpileRating(
        variant = parsedVariant,
        scores = modelScores,
        score = score ?: cawpileScore(modelScores),
    )
}

internal fun saveCawpileRequest(variant: CawpileVariant, scores: CawpileScores): SaveCawpileRequestDto =
    SaveCawpileRequestDto(
        variant = when (variant) {
            CawpileVariant.Fiction -> VariantFiction
            CawpileVariant.NonFiction -> VariantNonFiction
        },
        scores = CawpileScoresDto(
            c = scores.c,
            a = scores.a,
            w = scores.w,
            p = scores.p,
            i = scores.i,
            l = scores.l,
            e = scores.e,
        ),
    )
