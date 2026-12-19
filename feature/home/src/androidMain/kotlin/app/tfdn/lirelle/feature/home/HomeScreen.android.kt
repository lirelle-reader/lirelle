package app.tfdn.lirelle.feature.home

import androidx.annotation.StringRes
import app.tfdn.lirelle.core.library.model.HomeRowKind

@StringRes
fun HomeRowKind.titleRes(): Int = when (this) {
    HomeRowKind.Continue -> R.string.home_row_continue
    HomeRowKind.WantToRead -> R.string.home_row_want_to_read
    HomeRowKind.UpNext -> R.string.home_row_up_next
    HomeRowKind.RecentlyAdded -> R.string.home_row_recently_added
}
