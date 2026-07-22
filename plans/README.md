# Animation improvement plans

| # | Plan | Severity | Status |
| --- | --- | --- | --- |
| 001 | Establish the shared motion language | HIGH | DONE |
| 002 | Remove unbounded and unjustified motion | HIGH | DONE |
| 003 | Fix dashboard animation performance | HIGH | DONE |
| 004 | Tune shared overlays and transient surfaces | MEDIUM | DONE |
| 005 | Connect registration modal, steps, drawer, and completion | HIGH | DONE |

## Recommended execution order

1. `001` establishes the exact tokens and reduced-motion contract required by every later plan.
2. `002` removes high-frequency and unbounded motion before additive work.
3. `003` removes layout/paint animation from the busiest data view.
4. `004` tunes the shared transient surfaces used as exemplars.
5. `005` applies that vocabulary to the core registration journey.

Dependencies: plans `002`–`005` depend on `001`; plan `005` also depends on the transition patterns finalized by `004`.
