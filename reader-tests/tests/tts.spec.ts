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
