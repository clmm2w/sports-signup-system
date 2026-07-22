# 001 — Establish the shared motion language

- **Status**: DONE
- **Commit**: ae5d1a7
- **Severity**: HIGH
- **Category**: Cohesion & tokens / Accessibility
- **Estimated scope**: 8 files, small CSS-only edits

## Problem

The product has no shared easing or duration tokens, so the same intended curve is handwritten with several spellings and timings:

```css
/* sign-up-frontend/src/assets/main.css:3-38 — current */
:root { /* colors, shadows, radii and type only */ }

/* sign-up-frontend/src/components/GlobalToast.vue:58 — current */
transition: opacity 0.18s ease, transform 0.22s cubic-bezier(.2,.8,.2,1);
```

The global reduced-motion rule also forces every animation and transition to `0.01ms !important`, overriding the useful opacity-only fallbacks already defined by `GlobalToast` and `AppDialog`.

## Target

Add the exact shared vocabulary to `:root`:

```css
--ease-out: cubic-bezier(0.23, 1, 0.32, 1);
--ease-in-out: cubic-bezier(0.77, 0, 0.175, 1);
--ease-drawer: cubic-bezier(0.32, 0.72, 0, 1);
--duration-press: 140ms;
--duration-fast: 160ms;
--duration-base: 200ms;
--duration-panel: 240ms;
```

Remove the blanket `animation-duration`, `animation-iteration-count`, and `transition-duration` overrides. Keep `scroll-behavior: auto !important`; component-level reduced-motion rules must retain opacity/color feedback and remove only positional transforms.

Replace repeated deliberate curves in `App.vue`, `GlobalToast.vue`, `AppDialog.vue`, `HomeView.vue`, `AdminConsoleView.vue`, `BackofficeDashboard.vue`, and `EventPassCard.vue` with the shared tokens.

## Repo conventions to follow

- Design tokens already live in `sign-up-frontend/src/assets/main.css:3-38`.
- Component-specific reduced-motion fallbacks already exist in `sign-up-frontend/src/components/GlobalToast.vue:67-71` and `sign-up-frontend/src/components/ui/AppDialog.vue:95`.

## Steps

1. Add the exact easing and duration tokens to `sign-up-frontend/src/assets/main.css`.
2. Replace the repeated `cubic-bezier(.2,.8,.2,1)` declarations in the listed files with `var(--ease-out)` or `var(--ease-drawer)` according to whether the surface enters/exits or slides.
3. Replace on-screen toggle/chevron transforms with `var(--ease-in-out)`.
4. Remove the blanket reduced-motion duration override from `main.css` and the duplicate override in `BackofficeDashboard.vue`.
5. Keep component opacity/color fallbacks at 120–200ms and remove positional transforms in reduced-motion mode.

## Boundaries

- Do NOT add an animation library or dependency.
- Do NOT change colors, layout, copy, or business logic.
- Do NOT alter backend files.
- If a cited declaration no longer exists, stop for that file instead of inventing a replacement.

## Verification

- **Mechanical**: run `cd sign-up-frontend && npm run build`; expect exit code 0.
- **Feel check**: compare toast, dialog, account menu, and mobile drawer at normal speed and 10% playback. Their starts must feel equally responsive, with no abrupt final stop.
- Toggle `prefers-reduced-motion: reduce`; toast/dialog opacity must remain visible while position movement disappears.
- **Done when**: shared values are tokenized, no global `0.01ms` rule remains, and reduced-motion component fallbacks are no longer overridden.
