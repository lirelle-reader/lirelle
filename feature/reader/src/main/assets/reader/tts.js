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
    drawnBlockKey: null,
    cachedDoc: null,
    cachedRanges: [],
    cachedTokensDoc: null,
    cachedTokensKey: null,
    cachedTokens: [],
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
    if (tts.overlayer) {
        try {
            tts.overlayer.remove(BLOCK_KEY)
            tts.overlayer.remove(WORD_KEY)
        } catch {}
    }
    for (const c of contents()) {
        if (c && c.overlayer && c.overlayer !== tts.overlayer) {
            try {
                c.overlayer.remove(BLOCK_KEY)
                c.overlayer.remove(WORD_KEY)
            } catch {}
        }
    }
    tts.overlayer = null
    tts.drawnBlockKey = null
}

const normalizeToken = raw => (raw || '')
    .toLowerCase()
    .replace(/[\u2018\u2019\u201B\u02BC]/g, "'")
    .replace(/[\u2013\u2014]/g, '-')
    .replace(/\u0153/g, 'oe')
    .replace(/\u00E6/g, 'ae')
    .replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, '')

const collectBlockTokens = (doc, blockRange, cacheKey) => {
    if (tts.cachedTokensDoc === doc && tts.cachedTokensKey === cacheKey) return tts.cachedTokens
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
    const tokens = []
    const tokenRe = /[\p{L}\p{N}]+(?:['\u2018\u2019\u201B\u02BC\-][\p{L}\p{N}]+)*/gu
    for (const node of textNodes) {
        const value = node.nodeValue || ''
        tokenRe.lastIndex = 0
        for (let m = tokenRe.exec(value); m; m = tokenRe.exec(value)) {
            const norm = normalizeToken(m[0])
            if (norm) {
                tokens.push({ norm, node, start: m.index, end: m.index + m[0].length })
            }
        }
    }
    tts.cachedTokensDoc = doc
    tts.cachedTokensKey = cacheKey
    tts.cachedTokens = tokens
    return tokens
}

const findWordRange = (doc, blockRange, cacheKey, word, wordIndex) => {
    const needle = normalizeToken(word)
    if (!needle) return null
    const tokens = collectBlockTokens(doc, blockRange, cacheKey)
    if (tokens.length === 0) return null

    const hint = typeof wordIndex === 'number' && wordIndex >= 0
        ? Math.min(tokens.length - 1, wordIndex)
        : 0

    // 1) Exact normalized token match closest to wordIndex.
    let best = null
    let bestDist = Infinity
    for (let i = 0; i < tokens.length; i++) {
        if (tokens[i].norm === needle) {
            const dist = Math.abs(i - hint)
            if (dist < bestDist) {
                bestDist = dist
                best = tokens[i]
            }
        }
    }
    // 2) Fallback for elisions / hyphenated splits (e.g. "l'homme" vs "homme") near wordIndex.
    if (!best) {
        const start = Math.max(0, hint - 6)
        const end = Math.min(tokens.length - 1, hint + 6)
        for (let i = start; i <= end; i++) {
            const t = tokens[i]
            if (t.norm.includes(needle) || needle.includes(t.norm)) {
                const dist = Math.abs(i - hint)
                if (dist < bestDist) {
                    bestDist = dist
                    best = t
                }
            }
        }
    }
    if (!best) return null
    const range = doc.createRange()
    range.setStart(best.node, best.start)
    range.setEnd(best.node, best.end)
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
    const mark = tts.mark
    if (!mark) {
        clearOverlay()
        return
    }
    const content = contents().find(c => c.index === mark.sectionIndex)
    if (!content || !content.doc) {
        clearOverlay()
        if (mark.follow && !tts.touching() && tts.view) {
            tts.move(() => tts.view.goTo(mark.sectionIndex))
        }
        return
    }
    const ranges = collectBlockRanges(content.doc)
    const range = ranges[mark.blockIndex]
    if (!range) {
        clearOverlay()
        return
    }

    const wordRange = mark.word && !mark.paused
        ? findWordRange(
            content.doc,
            range,
            `${mark.sectionIndex}:${mark.blockIndex}`,
            mark.word,
            mark.wordIndex,
        )
        : null

    if (mark.follow && !tts.touching()) {
        const box = visibleBox(content.doc)
        const focusRange = wordRange || range
        if (!isRangeVisible(content.doc, focusRange, box)) {
            tts.move(() => tts.view.renderer.scrollToAnchor(focusRange))
        }
    }

    if (content.overlayer) {
        const blockCacheKey = `${mark.sectionIndex}:${mark.blockIndex}:${mark.paused ? 1 : 0}`
        if (tts.overlayer !== content.overlayer || tts.drawnBlockKey !== blockCacheKey) {
            clearOverlay()
            tts.overlayer = content.overlayer
            tts.drawnBlockKey = blockCacheKey
            content.overlayer.add(BLOCK_KEY, range, drawRects, {
                color: tts.accent,
                opacity: mark.paused ? 0.10 : 0.16,
            })
        } else {
            try {
                content.overlayer.remove(WORD_KEY)
            } catch {}
        }
        if (wordRange) {
            content.overlayer.add(WORD_KEY, wordRange, drawRects, {
                color: WORD_ACCENT,
                opacity: 0.45,
            })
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
    tts.cachedTokensDoc = null
    tts.cachedTokensKey = null
    tts.cachedTokens = []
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
