package app.tfdn.lirelle.feature.reader

import app.tfdn.lirelle.feature.reader.resources.Res
import app.tfdn.lirelle.feature.reader.resources.reader_align_book
import app.tfdn.lirelle.feature.reader.resources.reader_align_justify
import app.tfdn.lirelle.feature.reader.resources.reader_align_start
import app.tfdn.lirelle.feature.reader.resources.reader_edge_left
import app.tfdn.lirelle.feature.reader.resources.reader_edge_off
import app.tfdn.lirelle.feature.reader.resources.reader_edge_right
import app.tfdn.lirelle.feature.reader.resources.reader_flow_paginated
import app.tfdn.lirelle.feature.reader.resources.reader_flow_scrolled
import app.tfdn.lirelle.feature.reader.resources.reader_font_book
import app.tfdn.lirelle.feature.reader.resources.reader_font_dyslexic
import app.tfdn.lirelle.feature.reader.resources.reader_font_sans
import app.tfdn.lirelle.feature.reader.resources.reader_font_serif
import app.tfdn.lirelle.feature.reader.resources.reader_margins_medium
import app.tfdn.lirelle.feature.reader.resources.reader_margins_narrow
import app.tfdn.lirelle.feature.reader.resources.reader_margins_wide
import app.tfdn.lirelle.feature.reader.resources.reader_slot_battery
import app.tfdn.lirelle.feature.reader.resources.reader_slot_book_percent
import app.tfdn.lirelle.feature.reader.resources.reader_slot_book_title
import app.tfdn.lirelle.feature.reader.resources.reader_slot_chapter_percent
import app.tfdn.lirelle.feature.reader.resources.reader_slot_chapter_title
import app.tfdn.lirelle.feature.reader.resources.reader_slot_nothing
import app.tfdn.lirelle.feature.reader.resources.reader_slot_pages_left
import app.tfdn.lirelle.feature.reader.resources.reader_slot_time
import app.tfdn.lirelle.feature.reader.resources.reader_theme_black
import app.tfdn.lirelle.feature.reader.resources.reader_theme_dark
import app.tfdn.lirelle.feature.reader.resources.reader_theme_light
import app.tfdn.lirelle.feature.reader.resources.reader_theme_sepia
import app.tfdn.lirelle.feature.reader.resources.reader_theme_system
import app.tfdn.lirelle.feature.reader.resources.reader_transition_cover
import app.tfdn.lirelle.feature.reader.resources.reader_transition_fade
import app.tfdn.lirelle.feature.reader.resources.reader_transition_none
import app.tfdn.lirelle.feature.reader.resources.reader_transition_slide

import org.jetbrains.compose.resources.StringResource
import app.tfdn.lirelle.core.reader.settings.BrightnessEdge
import app.tfdn.lirelle.core.reader.settings.MarginSize
import app.tfdn.lirelle.core.reader.settings.PageTransition
import app.tfdn.lirelle.core.reader.settings.ReaderAlign
import app.tfdn.lirelle.core.reader.settings.ReaderFlow
import app.tfdn.lirelle.core.reader.settings.ReaderFont
import app.tfdn.lirelle.core.reader.settings.ReaderTheme
import app.tfdn.lirelle.core.reader.settings.RunningSlot

/* The names of the choices offered in the reading settings. */

internal val ReaderTheme.label: StringResource
    get() = when (this) {
        ReaderTheme.System -> Res.string.reader_theme_system
        ReaderTheme.Light -> Res.string.reader_theme_light
        ReaderTheme.Sepia -> Res.string.reader_theme_sepia
        ReaderTheme.Dark -> Res.string.reader_theme_dark
        ReaderTheme.Black -> Res.string.reader_theme_black
    }

internal val ReaderFont.label: StringResource
    get() = when (this) {
        ReaderFont.Book -> Res.string.reader_font_book
        ReaderFont.Serif -> Res.string.reader_font_serif
        ReaderFont.Sans -> Res.string.reader_font_sans
        ReaderFont.Dyslexic -> Res.string.reader_font_dyslexic
    }

internal val MarginSize.label: StringResource
    get() = when (this) {
        MarginSize.Narrow -> Res.string.reader_margins_narrow
        MarginSize.Medium -> Res.string.reader_margins_medium
        MarginSize.Wide -> Res.string.reader_margins_wide
    }

internal val ReaderAlign.label: StringResource
    get() = when (this) {
        ReaderAlign.Book -> Res.string.reader_align_book
        ReaderAlign.Justify -> Res.string.reader_align_justify
        ReaderAlign.Start -> Res.string.reader_align_start
    }

internal val ReaderFlow.label: StringResource
    get() = when (this) {
        ReaderFlow.Paginated -> Res.string.reader_flow_paginated
        ReaderFlow.Scrolled -> Res.string.reader_flow_scrolled
    }

internal val PageTransition.label: StringResource
    get() = when (this) {
        PageTransition.Slide -> Res.string.reader_transition_slide
        PageTransition.Cover -> Res.string.reader_transition_cover
        PageTransition.Fade -> Res.string.reader_transition_fade
        PageTransition.None -> Res.string.reader_transition_none
    }

internal val BrightnessEdge.label: StringResource
    get() = when (this) {
        BrightnessEdge.Left -> Res.string.reader_edge_left
        BrightnessEdge.Right -> Res.string.reader_edge_right
        BrightnessEdge.Off -> Res.string.reader_edge_off
    }

internal val RunningSlot.label: StringResource
    get() = when (this) {
        RunningSlot.Nothing -> Res.string.reader_slot_nothing
        RunningSlot.BookTitle -> Res.string.reader_slot_book_title
        RunningSlot.ChapterTitle -> Res.string.reader_slot_chapter_title
        RunningSlot.BookPercent -> Res.string.reader_slot_book_percent
        RunningSlot.ChapterPercent -> Res.string.reader_slot_chapter_percent
        RunningSlot.PagesLeftInChapter -> Res.string.reader_slot_pages_left
        RunningSlot.Time -> Res.string.reader_slot_time
        RunningSlot.Battery -> Res.string.reader_slot_battery
    }
