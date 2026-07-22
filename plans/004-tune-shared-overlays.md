# 004 — Tune shared overlays and transient surfaces

- **Status**: DONE
- **Commit**: ae5d1a7
- **Severity**: MEDIUM
- **Category**: Easing & duration / Physicality / Interruptibility
- **Estimated scope**: 4 files, small template and CSS edits

## Problem

Toast and dialog share symmetric enter/exit declarations with weak `ease`, and the mobile sidebar scrim is mounted instantly while the drawer itself slides:

```css
/* sign-up-frontend/src/components/GlobalToast.vue:56-64 — current */
.global-toast-fade-enter-active,
.global-toast-fade-leave-active {
  transition: opacity 0.18s ease, transform 0.22s cubic-bezier(.2,.8,.2,1);
}
```

```vue
<!-- sign-up-frontend/src/views/admin/AdminConsoleView.vue:157 — current -->
<button v-if="isSidebarOpen" class="sidebar-scrim" ...></button>
```

## Target

- Entering toast: transform and opacity at 200ms `var(--ease-out)`; leaving toast: 160ms `var(--ease-out)` along the same top-edge path.
- Dialog panel: enter at 240ms `var(--ease-out)`, exit at 180ms `var(--ease-out)`; overlay opacity 200ms enter / 160ms exit.
- Mobile sidebar uses `var(--ease-drawer)` at 260ms; its scrim uses a Vue opacity transition with 200ms enter / 160ms exit.
- Reduced motion keeps 120ms opacity and removes translation/scale.

## Repo conventions to follow

- Vue `<Transition name="...">` classes already exist in `GlobalToast.vue` and `AppDialog.vue`.
- The sidebar state already lives in `AdminConsoleView.vue`; only wrap its scrim in a Vue transition.

## Steps

1. Split toast enter-active and leave-active declarations and use exact asymmetric durations.
2. Split AppDialog overlay/panel enter and leave declarations; retain centered modal origin and mobile bottom-sheet direction.
3. Wrap the sidebar scrim in `<Transition name="sidebar-scrim">` and add opacity-only enter/leave rules.
4. Replace chevron/toggle transform easing with `var(--ease-in-out)`.
5. Ensure every reduced-motion branch retains opacity but removes movement.

## Boundaries

- Do NOT change toast timing, queueing, text, or roles.
- Do NOT change dialog focus management or dismissal semantics.
- Do NOT alter sidebar navigation state or breakpoint behavior.

## Verification

- **Mechanical**: `cd sign-up-frontend && npm run build` exits 0.
- **Feel check**: spam toast replacement, open/close dialog rapidly, and reverse the mobile sidebar before it settles; CSS transitions must retarget from the current visual state.
- At 10% playback, the sidebar and scrim start/finish together; dialog stays centered on desktop and rises from the bottom on mobile.
- Reduced motion keeps brief fades without transform.
- **Done when**: transient surfaces have strong easing, asymmetric response timing, correct spatial paths, and matching scrims.
