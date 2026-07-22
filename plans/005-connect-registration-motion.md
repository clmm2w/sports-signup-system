# 005 — Connect registration modal, steps, drawer, and completion

- **Status**: DONE
- **Commit**: ae5d1a7
- **Severity**: HIGH
- **Category**: Missed opportunities / Physicality / Accessibility
- **Estimated scope**: 2 files, moderate template and CSS edits

## Problem

The main user signup modal, its six step bodies, the bottom list drawer, and the mirrored admin signup flow are inserted directly with `v-if`:

```vue
<!-- sign-up-frontend/src/views/user/EventDetailView.vue:2241-2283 — current -->
<div v-if="showSignupModal" class="modal-overlay">
  <div class="signup-modal glass">
    ...
    <div v-if="currentStep === 1" class="step-content">
```

```vue
<!-- sign-up-frontend/src/views/user/EventDetailView.vue:2664-2669 — current -->
<div v-if="showSignupListDrawer" class="signup-list-drawer-overlay">
  <section class="signup-list-drawer">
```

The progress indicator animates while the form body teleports. Submission then blocks on native `alert()` before showing the rare completion state (`EventDetailView.vue:2085-2088`).

## Target

- Wrap signup modal overlays in Vue transitions: overlay opacity 200ms enter / 160ms exit; centered panel `translateY(12px) scale(.98)` to settled at 240ms `var(--ease-out)`; reduced motion uses opacity only.
- Step bodies use `<Transition name="signup-step" mode="out-in">` keyed by step. Enter from `opacity: 0; transform: translateY(8px)` at 200ms `var(--ease-out)`; leave to `opacity: 0; transform: translateY(-4px)` at 140ms `var(--ease-out)`. Reduced motion uses opacity only.
- The bottom drawer enters from `translateY(100%)` at 260ms `var(--ease-drawer)` and exits on the same edge at 180ms `var(--ease-out)`; overlay fades asymmetrically.
- Replace the success `alert()` with the existing global toast, then show the completion step. Give only the completion icon a rare, restrained `scale(.95)` + opacity entrance at 240ms `var(--ease-out)`; no bounce.
- Mirror step/modal behavior in `views/admin/modules/EventHome.vue`.

## Repo conventions to follow

- `GlobalToast.vue` and `AppDialog.vue` are the Vue Transition exemplars.
- `EventHome.vue:4,16` already imports and initializes `useToast`; import the same composable in `EventDetailView.vue` rather than adding a notification system.

## Steps

1. Wrap the user signup modal and list drawer in named Vue transitions; add exact scoped transition classes.
2. Render one keyed user step body through a single `mode="out-in"` transition while preserving each existing step's DOM and condition.
3. Replace success-only native alert with `showToast`; keep validation/error alerts out of scope.
4. Add the restrained completion-icon entrance and its reduced-motion fallback.
5. Apply matching modal and keyed step transitions to the admin signup flow in `EventHome.vue`.
6. Replace progress-indicator `transition: all` as specified by plan 002; do not animate step-circle layout properties.

## Boundaries

- Do NOT change step order, validation, API payloads, draft persistence, focus behavior, or submission timing.
- Do NOT stagger form fields or animate list/table data.
- Do NOT add bounce, confetti, or a dependency.
- Keep nested maintenance dialogs functionally unchanged unless wrapping them is required for valid Vue structure.

## Verification

- **Mechanical**: `cd sign-up-frontend && npm run build` exits 0.
- **Feel check**: open/close signup, move forward/back rapidly, open/close the bottom list drawer, and submit a successful registration. Surfaces must enter from their spatial source and leave along the same path; step changes must never show two interactive forms together.
- Use DevTools at 10% playback to confirm overlay/panel coordination and no `scale(0)`.
- Toggle reduced motion: all positional movement disappears but brief opacity feedback remains.
- **Done when**: the primary signup journey has continuous, interruptible, frequency-appropriate motion with no blocking success alert.
