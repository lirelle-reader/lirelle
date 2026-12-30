import { expect, test } from '@playwright/test'
import { openBook, send, startReader, waitFor } from './harness'

test('ttsFind returns the visible section and block index, and ttsMark draws and clears overlays', async ({ page }) => {
    await startReader(page)
    await openBook(page, 'basic')

    await send(page, { type: 'ttsFind', requestId: 7 })
    const found = await waitFor(page, 'ttsFound')
    expect(found.requestId).toBe(7)
    expect(found.sectionIndex).toBeGreaterThanOrEqual(0)
    expect(found.blockIndex).toBeGreaterThanOrEqual(0)

    await send(page, {
        type: 'ttsMark',
        sectionIndex: found.sectionIndex,
        blockIndex: found.blockIndex,
        word: 'Chapter',
        wordIndex: 0,
        paused: false,
        follow: true,
    })

    const rectCount = await page.evaluate(() => {
        const view = document.getElementById('view') as any
        const content = view.renderer.getContents()[0]
        return content?.overlayer?.element?.querySelectorAll('rect').length ?? 0
    })
    expect(rectCount).toBeGreaterThan(0)

    await send(page, { type: 'ttsClear' })
    const afterClear = await page.evaluate(() => {
        const view = document.getElementById('view') as any
        const content = view.renderer.getContents()[0]
        return content?.overlayer?.element?.querySelectorAll('rect').length ?? 0
    })
    expect(afterClear).toBe(0)
})

test('ttsFind with a selection CFI resolves the matching block index and moves highlight cleanly', async ({ page }) => {
    await startReader(page)
    await openBook(page, 'basic')

    const cfi = await page.evaluate(() => {
        const view = document.getElementById('view') as any
        const { doc, index } = view.renderer.getContents()[0]
        const paras = [...doc.querySelectorAll('p')]
        const target = paras[2] || paras[paras.length - 1]
        const r = doc.createRange()
        r.selectNodeContents(target)
        return view.getCFI(index, r) as string
    })

    // Highlight block 0 first (simulating an active TTS session)
    await send(page, {
        type: 'ttsMark',
        sectionIndex: 0,
        blockIndex: 0,
        paused: false,
        follow: true,
    })

    await send(page, { type: 'ttsClear' })
    await send(page, { type: 'ttsFind', requestId: 9, cfi })
    const found = await waitFor(page, 'ttsFound')
    expect(found.requestId).toBe(9)
    expect(found.blockIndex).toBeGreaterThan(0)
})

test('ttsMark highlights elided French words inside paragraphs with inline footnotes and line breaks', async ({ page }) => {
    await startReader(page)
    await openBook(page, 'basic')

    await page.evaluate(() => {
        const view = document.getElementById('view') as any
        const { doc } = view.renderer.getContents()[0]
        const p = doc.createElement('p')
        p.innerHTML = 'Aujourd\u2019hui, l\u2019asile<sup><a href="#n1">1</a></sup><br/>semble calme.'
        doc.body.appendChild(p)
    })

    const lastBlockIndex = await page.evaluate(() => {
        const view = document.getElementById('view') as any
        const { doc } = view.renderer.getContents()[0]
        const BLOCK_TAGS = new Set([
            'article', 'aside', 'audio', 'blockquote', 'caption', 'details', 'dialog', 'div',
            'dl', 'dt', 'dd', 'figure', 'footer', 'form', 'figcaption',
            'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'header', 'hgroup', 'hr',
            'li', 'main', 'math', 'nav', 'ol', 'p', 'pre', 'section', 'tr',
        ])
        let count = 0
        let last: Range | null = null
        const walker = doc.createTreeWalker(doc.body, NodeFilter.SHOW_ELEMENT)
        for (let node = walker.nextNode(); node; node = walker.nextNode()) {
            const tag = node.tagName ? node.tagName.toLowerCase() : ''
            if (!BLOCK_TAGS.has(tag)) continue
            if (last) {
                last.setEndBefore(node)
                if (last.toString().trim().length > 0) count++
            }
            last = doc.createRange()
            last.setStart(node, 0)
        }
        if (last) {
            last.setEndAfter(doc.body.lastChild || doc.body)
            if (last.toString().trim().length > 0) count++
        }
        return count - 1
    })

    await send(page, { type: 'ttsClear' })
    await page.evaluate(() => {
        const view = document.getElementById('view') as any
        const content = view.renderer.getContents()[0]
        const overlayer = content.overlayer
        const w = window as any
        w.__capturedWordText = null
        if (!overlayer.__wrappedForTest) {
            const origAdd = overlayer.add.bind(overlayer)
            overlayer.add = (key: string, range: Range, ...rest: any[]) => {
                if (key === '__lirelle_tts_word__') {
                    w.__capturedWordText = range.toString()
                }
                return origAdd(key, range, ...rest)
            }
            overlayer.__wrappedForTest = true
        }
    })
    await send(page, {
        type: 'ttsMark',
        sectionIndex: 0,
        blockIndex: lastBlockIndex,
        word: "l'asile",
        wordIndex: 1,
        paused: false,
        follow: false,
    })

    const capturedWord = await page.evaluate(() => (window as any).__capturedWordText as string | null)
    expect(capturedWord).toBe('l\u2019asile')
})
