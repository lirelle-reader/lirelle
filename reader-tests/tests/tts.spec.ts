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
