# 003 — Fix dashboard animation performance

- **Status**: DONE
- **Commit**: ae5d1a7
- **Severity**: HIGH
- **Category**: Performance / Accessibility
- **Estimated scope**: 2 files, moderate CSS edits

## Problem

The dashboard animates chart height for 400ms and loading skeletons animate `background-position`, both of which cause layout or paint on every frame:

```css
/* sign-up-frontend/src/components/BackofficeDashboard.vue:527,541,548 — current */
.trend-bar { transition: height 0.4s ease; }
.skeleton-card, .skeleton-panel { animation: shimmer 1.4s infinite; }
@keyframes shimmer { to { background-position: -200% 0; } }
```

`sign-up-frontend/src/components/ui/SkeletonBlock.vue:8` repeats the background-position shimmer.

## Target

- Data bars update height without animation. Functional data should settle immediately.
- Skeletons keep a static base and use an overflow-clipped pseudo-element that translates on the compositor:

```css
.skeleton::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(90deg, transparent, rgba(255,255,255,.72), transparent);
  transform: translateX(-100%);
  animation: skeleton-sweep 1.35s linear infinite;
}
@keyframes skeleton-sweep { to { transform: translateX(100%); } }
```

Reduced motion hides the moving pseudo-element and retains the static skeleton base.

## Repo conventions to follow

- Loading spinners in `AppButton.vue:58-60` already animate only `transform` and slow under reduced motion.
- Use the existing skeleton colors; this plan changes motion properties only.

## Steps

1. Remove `transition: height 0.4s ease` from `BackofficeDashboard.vue`.
2. Convert dashboard skeleton shimmer from background-position to a translated `::after` overlay; add `position: relative; overflow: hidden` to the skeleton blocks.
3. Apply the same pattern in `components/ui/SkeletonBlock.vue`.
4. In reduced-motion mode, hide the moving overlay but retain the base placeholder.
5. Gate dashboard hover transforms behind `@media (hover: hover) and (pointer: fine)`.

## Boundaries

- Do NOT change dashboard data computation, dimensions, or DOM order.
- Do NOT add canvas, JavaScript animation, or dependencies.
- Do NOT animate chart height, width, top, left, margin, or padding.

## Verification

- **Mechanical**: `rg -n 'transition:\s*height|background-position' sign-up-frontend/src/components` finds no animation declarations; `cd sign-up-frontend && npm run build` exits 0.
- **Feel check**: throttle CPU 6× while dashboard loads; skeleton sweep must remain smooth and the dashboard must not visibly reflow after data resolves.
- Toggle reduced motion; skeletons remain visible but static.
- **Done when**: dashboard motion is compositor-only and hover movement cannot false-trigger on touch.
