# 002 — Remove unbounded and unjustified motion

- **Status**: DONE
- **Commit**: ae5d1a7
- **Severity**: HIGH
- **Category**: Purpose & frequency / Performance / Physicality
- **Estimated scope**: 4 files, small template and CSS edits

## Problem

Public route navigation animates every route change without expressing hierarchy, while nine selectors use unbounded `transition: all`:

```vue
<!-- sign-up-frontend/src/App.vue:9-13 — current -->
<Transition v-if="!currentRoute.path.startsWith('/admin')" name="route-smooth" appear>
  <component :is="Component" :key="currentRoute.fullPath" />
</Transition>
```

```css
/* sign-up-frontend/src/views/user/EventDetailView.vue:3508,4099,4507,5463 — current */
transition: all 0.2s ease;

/* sign-up-frontend/src/views/admin/modules/EventHome.vue:1324,1385,1532,1761 — current */
transition: all 0.2s ease;
```

The login mode switch repeats the same issue at `LoginView.vue:572`. Global press feedback at `main.css:81-83` also jumps to `scale(.98)` without a transition on otherwise unstyled buttons.

## Target

- Remove the public route enter/leave transform and render the routed component directly.
- Replace every `transition: all` with explicit affected properties only:

```css
transition: background-color var(--duration-fast) ease,
  border-color var(--duration-fast) ease,
  color var(--duration-fast) ease,
  box-shadow var(--duration-fast) ease;
```

- Button press feedback uses `transform: scale(0.97)` with `transition: transform var(--duration-press) var(--ease-out)`, but must not overwrite a component's own transform transition.

## Repo conventions to follow

- Shared admin buttons already enumerate their properties in `sign-up-frontend/src/assets/main.css:216-220`.
- `AppButton.vue:42-46` is the exemplar for explicit button transitions and `scale(.97)`.

## Steps

1. Simplify `sign-up-frontend/src/App.vue` to render route components without `route-smooth`; remove its obsolete style block.
2. Replace `transition: all` in `LoginView.vue`, `EventDetailView.vue`, and `EventHome.vue` with exact property lists matching each selector's active/hover states.
3. Add a transform transition only to shared plain buttons that currently receive global press scaling without one; do not use `transition: all`.
4. Change `AppDialog.vue` close-button press from `scale(.92)` to `scale(.97)`.

## Boundaries

- Do NOT animate table rows, pagination changes, or keyboard-driven navigation.
- Do NOT change component structure beyond removing the route transition wrapper.
- Do NOT alter validation or signup logic.
- Do NOT add dependencies.

## Verification

- **Mechanical**: `rg -n 'transition:\\s*all' sign-up-frontend/src` returns no matches; `cd sign-up-frontend && npm run build` exits 0.
- **Feel check**: switch login modes and signup tabs rapidly. Color/border state must retarget cleanly with no layout motion. Navigate public routes; navigation should be immediate.
- At 10% playback, plain button press feedback must scale subtly and return without snapping.
- **Done when**: no unbounded transitions remain and high-frequency route changes do not animate.
