# TextField
A labelled single-line input with helper or error text below; the label is always visible (no placeholder-only fields).

States: default (1px `--border-control`), focused (2px `--focus`), error (2px `--error` + error icon + message in `--error`), disabled.
Rules: height ≥ `--touch-min`; input text is `body` 16px (avoids zoom on web); errors say how to fix, not just what is wrong; set the right keyboard (`tel`, `email`, numeric); never clear a field on error.
Consumer provides: label, value, helper text, error message, keyboard type, autofill hint.
