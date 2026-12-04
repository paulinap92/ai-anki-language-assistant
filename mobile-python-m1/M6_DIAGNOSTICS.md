# M6 hotfix 0.1.1
Physical device launched successfully. User reported "Operation failed" after starting initial generation tests. Exact failing operation and cause not yet confirmed.
The original MobileActivity caught every exception and exposed only a generic failure. New Create wrapper and explicit saved text-provider check classify failures using fixed codes (status, type, stage), never exposing raw API responses, prompts, keys, or exception messages. Other activities still need equivalent diagnostics.
This is diagnostic instrumentation, not a confirmed repair of the device failure. Offline tests cover redaction and result forwarding. Real API verification is still performed only by user with their selected key.
