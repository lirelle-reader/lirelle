// Page-turn transitions for the paginated ebook reader (issue #327).
//
// Keeps foliate/ byte-for-byte untouched:
//  - `slide`: delegates to foliate-paginator's native `animated` horizontal slide and drag.
//  - `cover` / `fade`: removes `animated` so the paginator jumps immediately, then runs a
//    GPU-composited CSS View Transition (supported on Android WebView 120+ and iOS 18+ WKWebView),
//    with a simple opacity fade fallback for `fade` when `startViewTransition` is unavailable.
//  - `none`: removes `animated` for instant e-ink-style turns.
//
// System reduced-motion preferences (`prefers-reduced-motion: reduce`) always resolve to `none`.

const FADE_OUT_MS = 140
const FADE_IN_MS = 160
const EASE_STANDARD = 'cubic-bezier(0.4, 0, 0.2, 1)'
const TRANSITION_ATTR = 'data-lirelle-transition'
const DIR_ATTR = 'data-lirelle-dir'
const RTL_ATTR = 'data-lirelle-rtl'

let activeTransition = null
let reducedMotionQuery = null
let fallbackTimer = 0

const prefersReducedMotion = () => {
    try {
        return !!(window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches)
    } catch (_) {
        return false
    }
}

export const effectiveTransition = settings => {
    if (prefersReducedMotion()) return 'none'
    const mode = settings && settings.pageTransition
    return mode === 'cover' || mode === 'fade' || mode === 'none' ? mode : 'slide'
}

export const applyTransitionSetting = (view, settings) => {
    const renderer = view && view.renderer
    if (!renderer || view.isFixedLayout) return
    if (effectiveTransition(settings) === 'slide') renderer.setAttribute('animated', '')
    else renderer.removeAttribute('animated')
}

export const watchReducedMotion = onChange => {
    if (!window.matchMedia || reducedMotionQuery) return
    try {
        reducedMotionQuery = window.matchMedia('(prefers-reduced-motion: reduce)')
        if (reducedMotionQuery.addEventListener) reducedMotionQuery.addEventListener('change', onChange)
    } catch (_) {
        reducedMotionQuery = null
    }
}

const clearAttrs = () => {
    const root = document.documentElement
    root.removeAttribute(TRANSITION_ATTR)
    root.removeAttribute(DIR_ATTR)
    root.removeAttribute(RTL_ATTR)
}

const cancelActiveTransition = () => {
    if (activeTransition) {
        const current = activeTransition
        activeTransition = null
        try {
            current.skipTransition()
        } catch (_) {
            // Already finished or skipped.
        }
        clearAttrs()
    }
    if (fallbackTimer) {
        clearTimeout(fallbackTimer)
        fallbackTimer = 0
    }
}

// Waits until the engine has updated the DOM (relocate event) rather than waiting for
// foliate-paginator's trailing 100 ms lock release, so the View Transition starts immediately.
// Never await requestAnimationFrame inside startViewTransition's update callback: rendering is
// suppressed until that callback resolves, which can stall until the browser's 4 s timeout.
const waitForTurnPaint = (renderer, turnPromise, timeoutMs) => new Promise(resolve => {
    let settled = false
    let timer = 0
    const finish = () => {
        if (settled) return
        settled = true
        clearTimeout(timer)
        renderer.removeEventListener('relocate', onRelocate, true)
        resolve()
    }
    const onRelocate = () => finish()
    renderer.addEventListener('relocate', onRelocate, true)
    timer = setTimeout(finish, timeoutMs)
    turnPromise.then(finish, finish)
})

const canAnimateBoundary = (renderer, forward) => {
    if (!renderer) return false
    if (forward && renderer.atEnd) return false
    if (!forward && renderer.atStart) return false
    return true
}

const runFallbackFade = (view, renderer, turn, timeoutMs) => {
    cancelActiveTransition()
    const style = view.style
    let turnPromise = Promise.resolve()
    const startTurn = () => {
        turnPromise = Promise.resolve().then(turn)
        return waitForTurnPaint(renderer, turnPromise, timeoutMs)
    }
    style.transition = `opacity ${FADE_OUT_MS}ms ${EASE_STANDARD}`
    style.opacity = '0'
    return new Promise(resolve => {
        fallbackTimer = setTimeout(() => {
            fallbackTimer = 0
            startTurn().then(() => {
                style.transition = `opacity ${FADE_IN_MS}ms ${EASE_STANDARD}`
                style.opacity = '1'
                fallbackTimer = setTimeout(() => {
                    fallbackTimer = 0
                    style.transition = ''
                    style.opacity = ''
                }, FADE_IN_MS)
                resolve(turnPromise)
            })
        }, FADE_OUT_MS)
    }).then(inner => inner)
}

export const runPageTransition = (view, { forward, rtl, mode, timeoutMs }, turn) => {
    if (mode !== 'cover' && mode !== 'fade') {
        cancelActiveTransition()
        return turn()
    }
    const renderer = view && view.renderer
    if (!renderer || view.isFixedLayout || !canAnimateBoundary(renderer, forward)) {
        return turn()
    }
    cancelActiveTransition()
    if (typeof document.startViewTransition !== 'function' || document.hidden) {
        return mode === 'fade' ? runFallbackFade(view, renderer, turn, timeoutMs) : turn()
    }

    const root = document.documentElement
    root.setAttribute(TRANSITION_ATTR, mode)
    root.setAttribute(DIR_ATTR, forward ? 'forward' : 'back')
    root.setAttribute(RTL_ATTR, rtl ? 'true' : 'false')

    let turnPromise = Promise.resolve()
    let transition
    try {
        transition = document.startViewTransition(() => {
            turnPromise = Promise.resolve().then(turn)
            return waitForTurnPaint(renderer, turnPromise, timeoutMs)
        })
    } catch (_) {
        clearAttrs()
        return turn()
    }
    activeTransition = transition
    transition.finished.then(
        () => {
            if (activeTransition === transition) {
                activeTransition = null
                clearAttrs()
            }
        },
        () => {
            if (activeTransition === transition) {
                activeTransition = null
                clearAttrs()
            }
        },
    )
    return new Promise((resolve, reject) => {
        transition.updateCallbackDone.then(
            () => turnPromise.then(resolve, reject),
            () => turnPromise.then(resolve, reject),
        )
    })
}
