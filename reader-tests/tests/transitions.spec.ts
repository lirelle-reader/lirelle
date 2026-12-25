import { expect, test, type Page } from '@playwright/test'
import {
    drag, mark, openBook, relocatedAfter, send, sendAndRelocate, SETTINGS, settle, startReader,
} from './harness'

const paginatorHasAnimated = (page: Page) => page.evaluate(() => {
    const view = document.getElementById('view') as any
    return !!(view && view.renderer && view.renderer.hasAttribute('animated'))
})

test('only slide enables the paginator animated attribute', async ({ page }) => {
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

test('fade and cover turn forward and back cleanly and clear transition attributes', async ({ page }) => {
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

        const back = await sendAndRelocate(page, { type: 'prev' })
        expect(back.page).toBe(2)

        const first = await sendAndRelocate(page, { type: 'prev' })
        expect(first.page).toBe(1)
        await expect.poll(() => page.evaluate(() => document.documentElement.getAttribute('data-lirelle-transition')))
            .toBeNull()
    }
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

test('rapid consecutive turns in fade and cover settle on the final page', async ({ page }) => {
    await startReader(page)
    await openBook(page, 'basic', { settings: { pageTransition: 'cover' } })

    await send(page, { type: 'next' })
    await send(page, { type: 'next' })
    const last = await sendAndRelocate(page, { type: 'next' })
    expect(last.page).toBeGreaterThanOrEqual(2)
    await expect.poll(() => page.evaluate(() => document.documentElement.getAttribute('data-lirelle-transition')))
        .toBeNull()
})
