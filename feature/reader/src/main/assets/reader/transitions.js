// Page-turn transitions for the paginated ebook reader (issue #327).
//
// Keeps foliate/ byte-for-byte untouched:
//  - `slide`: delegates to foliate-paginator's native `animated` horizontal slide and drag.
//  - `cover` / `fade`: removes `animated` so the paginator jumps immediately, then runs a
//    GPU-composited CSS View Transition (supported on Android WebView 120+ and iOS 18+ WKWebView),
//    with interactive finger-scrubbed View Transitions on horizontal swipe and a simple opacity
//    fade fallback for `fade` when `startViewTransition` is unavailable.
//  - `none`: removes `animated` for instant e-ink-style turns.
//
// System reduced-motion preferences (`prefers-reduced-motion: reduce`) always resolve to `none`.

const FADE_OUT_MS = 140
const FADE_IN_MS = 160
const DRAG_DURATION_MS = 1000
const DRAG_SETTLE_MIN_MS = 90
const DRAG_SETTLE_FULL_MS = 260
const EASE_STANDARD = 'cubic-bezier(0.4, 0, 0.2, 1)'
const TRANSITION_ATTR = 'data-lirelle-transition'
const DIR_ATTR = 'data-lirelle-dir'
const RTL_ATTR = 'data-lirelle-rtl'
const DRAG_ATTR = 'data-lirelle-drag'

let activeTransition = null
let activeDragRaf = 0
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
    if (settings && settings.flow === 'scrolled') {
        // The page-turn preference only applies to paginated flow; keep smooth scrolling
        // in Continuous flow unless reduced motion is active.
        if (prefersReducedMotion()) renderer.removeAttribute('animated')
        else renderer.setAttribute('animated', '')
        return
    }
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
    root.removeAttribute(DRAG_ATTR)
}

const cancelActiveTransition = () => {
    if (activeDragRaf) {
        cancelAnimationFrame(activeDragRaf)
        activeDragRaf = 0
    }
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
// Ignores blank sentinel pages on either side of a chapter (same filter as reader.js).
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
    const onRelocate = () => {
        if (renderer.pages > 2 && (renderer.page < 1 || renderer.page > renderer.pages - 2)) return
        finish()
    }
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

const clamp01 = n => (n < 0 ? 0 : n > 1 ? 1 : n)

const viewTransitionAnims = () => {
    if (typeof document.getAnimations !== 'function') return []
    return document.getAnimations().filter(anim => {
        const pseudo = anim.effect && anim.effect.pseudoElement
        return pseudo === '::view-transition-old(root)' || pseudo === '::view-transition-new(root)'
    })
}

const setDragProgress = (anims, progress) => {
    const time = Math.max(1, Math.min(DRAG_DURATION_MS - 1, clamp01(progress) * DRAG_DURATION_MS))
    for (const anim of anims) {
        try {
            anim.currentTime = time
        } catch (_) {
            // Animation may already have been cancelled.
        }
    }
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
    const cleanup = () => {
        if (activeTransition === transition) {
            activeTransition = null
            clearAttrs()
        }
    }
    transition.finished.then(cleanup, cleanup)
    return transition.updateCallbackDone.then(() => turnPromise, () => turnPromise)
}

// Interactive finger-tracked drag transition for `cover` and `fade` modes.
// Captures the old page and transitions to the target page inside a paused CSS View Transition,
// scrubbing `currentTime` 1:1 with the finger and easing smoothly to commit or revert on release.
export const beginDragTransition = (view, { forward, rtl, mode, timeoutMs }, turnForward, turnBack) => {
    if (mode !== 'cover' && mode !== 'fade') return null
    const renderer = view && view.renderer
    if (!renderer || view.isFixedLayout || !canAnimateBoundary(renderer, forward)) return null
    if (typeof document.startViewTransition !== 'function' || document.hidden) return null

    cancelActiveTransition()

    const root = document.documentElement
    root.setAttribute(TRANSITION_ATTR, mode)
    root.setAttribute(DIR_ATTR, forward ? 'forward' : 'back')
    root.setAttribute(RTL_ATTR, rtl ? 'true' : 'false')
    root.setAttribute(DRAG_ATTR, 'true')

    let forwardPromise = Promise.resolve()
    let transition
    try {
        transition = document.startViewTransition(() => {
            forwardPromise = Promise.resolve().then(turnForward)
            return waitForTurnPaint(renderer, forwardPromise, timeoutMs)
        })
    } catch (_) {
        clearAttrs()
        return null
    }
    activeTransition = transition

    const drag = {
        progress: 0,
        released: false,
        commit: false,
        settling: false,
        anims: null,
    }

    const cleanup = () => {
        if (activeTransition === transition) {
            activeTransition = null
            clearAttrs()
        }
    }
    transition.finished.then(cleanup, cleanup)

    const endTransition = () => {
        if (activeTransition === transition) {
            activeTransition = null
            try {
                transition.skipTransition()
            } catch (_) {
                // Already finished.
            }
            clearAttrs()
        }
    }

    const revertPage = () => Promise.resolve(forwardPromise)
        .catch(() => {})
        .then(() => {
            const backPromise = Promise.resolve().then(turnBack)
            return waitForTurnPaint(renderer, backPromise, timeoutMs)
        })
        .catch(() => {})
        .then(endTransition)

    const settle = commit => {
        if (drag.settling || activeTransition !== transition) return
        drag.settling = true
        const anims = drag.anims
        if (!anims || anims.length === 0) {
            if (commit) endTransition()
            else revertPage()
            return
        }
        const from = clamp01(drag.progress)
        const to = commit ? 1 : 0
        const duration = Math.max(DRAG_SETTLE_MIN_MS, Math.round(Math.abs(to - from) * DRAG_SETTLE_FULL_MS))
        const started = performance.now()
        const step = now => {
            if (activeTransition !== transition) {
                activeDragRaf = 0
                return
            }
            const t = clamp01((now - started) / duration)
            const eased = 1 - Math.pow(1 - t, 3)
            const value = from + (to - from) * eased
            if (t < 1) {
                setDragProgress(anims, value)
                activeDragRaf = requestAnimationFrame(step)
                return
            }
            activeDragRaf = 0
            if (commit) {
                setDragProgress(anims, 1)
                endTransition()
            } else {
                for (const anim of anims) {
                    try {
                        anim.currentTime = 0
                    } catch (_) {
                        // Already ended.
                    }
                }
                revertPage()
            }
        }
        activeDragRaf = requestAnimationFrame(step)
    }

    transition.ready.then(() => {
        if (activeTransition !== transition) return
        const anims = viewTransitionAnims()
        drag.anims = anims
        for (const anim of anims) {
            try {
                anim.pause()
            } catch (_) {
                // Ignore if already paused/finished.
            }
        }
        setDragProgress(anims, drag.progress)
        if (drag.released) settle(drag.commit)
    }, () => {
        if (drag.released && !drag.commit) revertPage()
        else cleanup()
    })

    return {
        forward,
        update(progress) {
            drag.progress = clamp01(progress)
            if (drag.anims && !drag.released) setDragProgress(drag.anims, drag.progress)
        },
        finish(commit) {
            if (drag.released) return
            drag.released = true
            drag.commit = !!commit
            if (drag.anims) settle(drag.commit)
        },
    }
}
