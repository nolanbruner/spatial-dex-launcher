# Data Model: M4 Input Injection

## InjectedPointer

| Field | Meaning |
|-------|---------|
| nx, ny | Normalized 0–1 panel UV |
| action | MotionEvent action |
| displayId | Focused VirtualDisplay id |
| delivered | Whether elevated inject succeeded |

## InjectPath

| Value | When |
|-------|------|
| Binder | Shizuku + IInputManager ok |
| Shell | Binder failed; shell fallback |
| LoggedOnly | Not elevated |
