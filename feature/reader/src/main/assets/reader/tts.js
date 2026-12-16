// Server-side captioned TTS read-along: block segmentation (aligned 1:1 with BookOrbit's
// htmlToBlocks / Foliate's BLOCK_TAGS), block + word highlighting via overlayer SVG rects,
// visible/selection block lookup, and auto-follow page turning.

import { onPage, visibleBox } from './geometry.js'
import { isColour } from './values.js'

const BLOCK_KEY = '__lirelle_tts_block__'
const WORD_KEY = '__lirelle_tts_word__'
const DEFAULT_ACCENT = '#1F2A55'
const WORD_ACCENT = '#F2B544'
const SLIVER_PX = 1

const BLOCK_TAGS = new Set([
    'article', 'aside', 'audio', 'blockquote', 'caption', 'details', 'dialog', 'div',
    'dl', 'dt', 'dd', 'figure', 'footer', 'form', 'figcaption',
    'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'header', 'hgroup', 'hr',
    'li', 'main', 'math', 'nav', 'ol', 'p', 'pre', 'section', 'tr',
])

const tts = {
    view: null,
    post: () => {},
    move: action => action(),
    touching: () => false,
    accent: DEFAULT_ACCENT,
    mark: null,
    overlayer: null,
    cachedDoc: null,
    cachedRanges: [],
}

const createSvg = tag => document.createElementNS('http://www.w3.org/2000/svg', tag)

const drawRects = (rects, { color, opacity }) => {
    const g = createSvg('g')
    g.setAttribute('fill', color)
    g.style.opacity = String(opacity)
    for (const { left, top, width, height } of rects) {
        const rect = createSvg('rect')
        rect.setAttribute('x', String(left))
        rect.setAttribute('y', String(top))
        rect.setAttribute('width', String(width))
        rect.setAttribute('height', String(height))
        rect.setAttribute('rx', '3')
        g.append(rect)
    }
    return g
}

const contents = () => {
    try {
        return tts.view && tts.view.renderer ? tts.view.renderer.getContents() : []
    } catch {
        return []
    }
}

const collectBlockRanges = doc => {
    if (!doc || !doc.body) return []
    if (tts.cachedDoc === doc) return tts.cachedRanges
    const body = doc.body
    const ranges = []
    let last = null
    const walker = doc.createTreeWalker(body, NodeFilter.SHOW_ELEMENT)
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        const tag = node.tagName ? node.tagName.toLowerCase() : ''
        if (!BLOCK_TAGS.has(tag)) continue
        if (last) {
            last.setEndBefore(node)
            if (last.toString().trim().length > 0) ranges.push(last)
        }
        last = doc.createRange()
        last.setStart(node, 0)
    }
    if (last) {
        last.setEndAfter(body.lastChild || body)
        if (last.toString().trim().length > 0) ranges.push(last)
    } else if (body.textContent && body.textContent.trim().length > 0) {
        const r = doc.createRange()
        r.selectNodeContents(body)
        ranges.push(r)
    }
    tts.cachedDoc = doc
    tts.cachedRanges = ranges
    return ranges
}

const clearOverlay = () => {
    if (!tts.overlayer) return
    try {
        tts.overlayer.remove(BLOCK_KEY)
        tts.overlayer.remove(WORD_KEY)
    } catch {}
    tts.overlayer = null
}

const findWordRange = (doc, blockRange, word, wordIndex) => {
    if (!word || !word.trim()) return null
    const target = word.trim().toLowerCase()
    const cleanTarget = target.replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, '')
    const needle = cleanTarget || target

    const textNodes = []
    const root = blockRange.commonAncestorContainer
    if (root.nodeType === Node.TEXT_NODE) {
        textNodes.push(root)
    } else {
        const walker = doc.createTreeWalker(root, NodeFilter.SHOW_TEXT)
        for (let n = walker.nextNode(); n; n = walker.nextNode()) {
            try {
                if (blockRange.intersectsNode(n)) textNodes.push(n)
            } catch {}
        }
    }

    const occurrences = []
    for (const node of textNodes) {
        const value = node.nodeValue || ''
        const lower = value.toLowerCase()
        let pos = 0
        while (pos < lower.length) {
            const idx = lower.indexOf(needle, pos)
            if (idx < 0) break
            occurrences.push({ node, start: idx, end: idx + needle.length })
            pos = idx + needle.length
        }
    }
    if (occurrences.length === 0) return null

    // Pick the occurrence closest to the relative word position in the block.
    const fullWords = blockRange.toString().trim().split(/\s+/).length || 1
    const ratio = typeof wordIndex === 'number' && wordIndex >= 0 ? Math.min(1, wordIndex / fullWords) : 0
    const chosenIdx = Math.min(occurrences.length - 1, Math.floor(ratio * occurrences.length))
    const chosen = occurrences[chosenIdx]
    const range = doc.createRange()
    range.setStart(chosen.node, chosen.start)
    range.setEnd(chosen.node, chosen.end)
    return range
}

const isRangeVisible = (doc, range, box) => {
    try {
        const rects = [...range.getClientRects()].filter(r => r.width > 0 && r.height > 0)
        if (rects.length === 0) return false
        return onPage(doc, rects).some(r =>
            r.right > box.left + SLIVER_PX && r.left < box.right - SLIVER_PX &&
            r.bottom > box.top + SLIVER_PX && r.top < box.bottom - SLIVER_PX)
    } catch {
        return false
    }
}

const renderMark = () => {
    clearOverlay()
    const mark = tts.mark
    if (!mark) return
    const content = contents().find(c => c.index === mark.sectionIndex)
    if (!content || !content.doc) {
        if (mark.follow && !tts.touching() && tts.view) {
            tts.move(() => tts.view.goTo(mark.sectionIndex))
        }
        return
    }
    const ranges = collectBlockRanges(content.doc)
    const range = ranges[mark.blockIndex]
    if (!range) return

    if (mark.follow && !tts.touching()) {
        const box = visibleBox(content.doc)
        if (!isRangeVisible(content.doc, range, box)) {
            tts.move(() => tts.view.renderer.scrollToAnchor(range))
        }
    }

    if (content.overlayer) {
        tts.overlayer = content.overlayer
        content.overlayer.add(BLOCK_KEY, range, drawRects, {
            color: tts.accent,
            opacity: mark.paused ? 0.10 : 0.16,
        })
        if (mark.word && !mark.paused) {
            const wordRange = findWordRange(content.doc, range, mark.word, mark.wordIndex)
            if (wordRange) {
                content.overlayer.add(WORD_KEY, wordRange, drawRects, {
                    color: WORD_ACCENT,
                    opacity: 0.45,
                })
            }
        }
    }
}

export const attachTts = (view, { post, move, touching }) => {
    tts.view = view
    tts.post = post
    tts.move = move
    tts.touching = touching
}

export const applyTtsSettings = settings => {
    if (settings && isColour(settings.link)) tts.accent = settings.link
    if (tts.mark) renderMark()
}

export const resetTts = () => {
    clearOverlay()
    tts.mark = null
    tts.cachedDoc = null
    tts.cachedRanges = []
}

export const ttsClear = () => {
    clearOverlay()
    tts.mark = null
}

export const ttsMark = message => {
    tts.mark = {
        sectionIndex: message.sectionIndex,
        blockIndex: message.blockIndex,
        word: message.word || null,
        wordIndex: typeof message.wordIndex === 'number' ? message.wordIndex : null,
        paused: !!message.paused,
        follow: !!message.follow,
    }
    renderMark()
}

export const ttsRelocated = () => {
    if (tts.mark) renderMark()
}

export const ttsFind = message => {
    const list = contents()
    if (list.length === 0) {
        tts.post({ type: 'ttsFound', requestId: message.requestId, sectionIndex: 0, blockIndex: 0 })
        return
    }
    let sectionIndex = list[0].index
    let foundIndex = 0
    if (message.cfi && tts.view && tts.view.resolveCFI) {
        try {
            const resolved = tts.view.resolveCFI(message.cfi)
            const content = list.find(c => c.index === resolved.index) || list[0]
            if (content && content.doc) {
                sectionIndex = content.index
                const ranges = collectBlockRanges(content.doc)
                const targetRange = resolved && resolved.anchor ? resolved.anchor(content.doc) : null
                if (targetRange) {
                    const match = ranges.findIndex(r => {
                        try {
                            return r.compareBoundaryPoints(Range.END_TO_START, targetRange) <= 0 &&
                                r.compareBoundaryPoints(Range.START_TO_END, targetRange) >= 0
                        } catch {
                            return false
                        }
                    })
                    if (match >= 0) foundIndex = match
                }
            }
        } catch {}
    } else {
        for (const content of list) {
            if (!content || !content.doc) continue
            const box = visibleBox(content.doc)
            const ranges = collectBlockRanges(content.doc)
            const match = ranges.findIndex(r => isRangeVisible(content.doc, r, box))
            if (match >= 0) {
                sectionIndex = content.index
                foundIndex = match
                break
            }
        }
    }
    tts.post({
        type: 'ttsFound',
        requestId: message.requestId,
        sectionIndex,
        blockIndex: foundIndex,
    })
}
