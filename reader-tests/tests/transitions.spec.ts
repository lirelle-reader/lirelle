import { expect, test, type Page } from '@playwright/test'
import {
    drag, mark, openBook, relocatedAfter, send, sendAndRelocate, SETTINGS, settle, startReader,
} from './harness'

const paginatorHasAnimated = (page: Page) => page.evaluate(() => {
    const view = document.getElementById('view') as any
    return !!(view && view.renderer && view.renderer.hasAttribute('animated'))
})

const currentPageNumber = (page: Page) => page.evaluate(() => {
    const view = document.getElementById('view') as any
    return view && view.renderer ? view.renderer.page : null
})

test('only slide enables the paginator animated attribute in paginated flow', async ({ page }) => {
    await startReader(page)
    await openBook(page, 'basic', { settings: { pageTransition: 'slide' } })
    expect(await paginatorHasAnimated(page)).toBe(true)

    for (const mode of ['cover', 'fade', 'none'] as const) {
        await send(page, { type: 'settings', settings: { ...SETTINGS, pageTransition: mode } })
        await expect.poll(() => paginatorHasAnimated(page)).toBe(false)
    }

    await send(page, { type: 'settings', settings: { ...SETTINGS, pageTransition: 'slide' } })
    await expect.poll(() => paginatorHasAnimated(page)).toBe(true)
})

test('scrolled flow keeps animated scrolling regardless of paginated pageTransition', async ({ page }) => {
    await startReader(page)
    await openBook(page, 'basic', { settings: { flow: 'scrolled', pageTransition: 'cover' } })
    expect(await paginatorHasAnimated(page)).toBe(true)

    for (const mode of ['fade', 'none', 'slide'] as const) {
        await send(page, { type: 'settings', settings: { ...SETTINGS, flow: 'scrolled', pageTransition: mode } })
        await expect.poll(() => paginatorHasAnimated(page)).toBe(true)
    }
})

test('none turns pages on next/prev and swipe without waiting on an animation', async ({ page }) => {
    await startReader(page)
    await openBook(page, 'basic', { settings: { pageTransition: 'none' } })
    expect(await paginatorHasAnimated(page)).toBe(false)

    const second = await sendAndRelocate(page, { type: 'next' })
    expect(second.page).toBe(2)

    const from = await mark(page)
    await drag(page, [320, 500], [60, 505])
    const third = await relocatedAfter(page, from)
    expect(third.page).toBe(3)

    const backFrom = await mark(page)
    await drag(page, [60, 500], [320, 505])
    const back = await relocatedAfter(page, backFrom)
    expect(back.page).toBe(2)
})

test('fade and cover turn forward and back cleanly on tap and interactive drag', async ({ page }) => {
    await startReader(page)
    await openBook(page, 'basic', { settings: { pageTransition: 'fade' } })

    for (const mode of ['fade', 'cover'] as const) {
        await send(page, { type: 'settings', settings: { ...SETTINGS, pageTransition: mode } })
        await settle(page)

        const second = await sendAndRelocate(page, { type: 'next' })
        expect(second.page).toBe(2)
        await expect.poll(() => page.evaluate(() => document.documentElement.getAttribute('data-lirelle-transition')))
            .toBeNull()

        const from = await mark(page)
        await drag(page, [320, 500], [60, 505])
        const third = await relocatedAfter(page, from)
        expect(third.page).toBe(3)
        await expect.poll(() => page.evaluate(() => document.documentElement.getAttribute('data-lirelle-drag')))
            .toBeNull()

        const back = await sendAndRelocate(page, { type: 'prev' })
        expect(back.page).toBe(2)

        const first = await sendAndRelocate(page, { type: 'prev' })
        expect(first.page).toBe(1)
        await expect.poll(() => page.evaluate(() => document.documentElement.getAttribute('data-lirelle-transition')))
            .toBeNull()
    }
})

test('short cancelled interactive drag in cover and fade reverts to the original page', async ({ page }) => {
    const errors: string[] = []
    page.on('pageerror', err => errors.push(err.message))
    await startReader(page)
    await openBook(page, 'basic', { settings: { pageTransition: 'cover' } })

    const second = await sendAndRelocate(page, { type: 'next' })
    expect(second.page).toBe(2)

    for (const mode of ['cover', 'fade'] as const) {
        await send(page, { type: 'settings', settings: { ...SETTINGS, pageTransition: mode } })
        await settle(page)

        // Slow, short drag (~10% of 390px viewport) below the 25% commit threshold.
        await drag(page, [300, 500], [260, 500], { steps: 10, holdMs: 200 })
        await expect.poll(() => page.evaluate(() => document.documentElement.getAttribute('data-lirelle-drag')))
            .toBeNull()
        await expect.poll(() => currentPageNumber(page)).toBe(2)
    }
    expect(errors).toEqual([])
})

test('interactive drag in cover tracks finger position live before release', async ({ page }) => {
    const errors: string[] = []
    page.on('pageerror', err => errors.push(err.message))
    await startReader(page)
    await openBook(page, 'basic', { settings: { pageTransition: 'cover' } })

    const cdp = await page.context().newCDPSession(page)
    const pt = (x: number, y: number) => [{ x, y }]
    await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: pt(350, 400) })
    await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: pt(320, 400) })
    await page.waitForTimeout(80)
    await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: pt(200, 400) })
    await page.waitForTimeout(60)

    const mid = await page.evaluate(() => ({
        drag: document.documentElement.getAttribute('data-lirelle-drag'),
        pausedCount: document.getAnimations().filter(a => a.playState === 'paused').length,
        transform: getComputedStyle(document.documentElement, '::view-transition-new(root)').transform,
    }))
    expect(mid.drag).toBe('true')
    expect(mid.pausedCount).toBe(2)
    expect(mid.transform).toContain('240, 0)')

    await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
    await expect.poll(() => page.evaluate(() => document.documentElement.getAttribute('data-lirelle-drag')))
        .toBeNull()
    await expect.poll(() => currentPageNumber(page)).toBe(2)
    expect(errors).toEqual([])
})

test('prefers-reduced-motion disables animated sliding even when slide is selected', async ({ page }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' })
    await startReader(page)
    await openBook(page, 'basic', { settings: { pageTransition: 'slide' } })
    expect(await paginatorHasAnimated(page)).toBe(false)

    const second = await sendAndRelocate(page, { type: 'next' })
    expect(second.page).toBe(2)
    expect(await page.evaluate(() => document.documentElement.getAttribute('data-lirelle-transition'))).toBeNull()
})

test('rapid consecutive turns in cover and fade advance cleanly and clear transition state', async ({ page }) => {
    await startReader(page)
    await openBook(page, 'basic', { settings: { pageTransition: 'cover' } })

    for (const mode of ['cover', 'fade'] as const) {
        await openBook(page, 'basic', { settings: { pageTransition: mode } })
        expect(await currentPageNumber(page)).toBe(1)

        await send(page, { type: 'next' })
        await send(page, { type: 'next' })
        const settled = await sendAndRelocate(page, { type: 'next' })
        expect(settled.page).toBe(4)
        await expect.poll(() => page.evaluate(() => document.documentElement.getAttribute('data-lirelle-transition')))
            .toBeNull()
    }
})
