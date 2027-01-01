<!-- Flash v1.5.0 · CI run 53207878139 · job soak -->
# Soak test (v1.5.0 scanner, live endpoints, nonstop)

- Window: 1804.1 s requested 1800 s
- Cycles: 175 · 5.82 cycles/min · crashes: 0
- Cycle duration: avg 10309 ms · p50 10706 ms · p95 13244 ms
- Gap between completed cycles: avg 10333 ms · max 14044 ms · violations > 15 s: 0
- Memory used: start 82 MB · end 86 MB · growth 4 MB
- Greens seen during soak: 0

Assertion: no gap above 15 s between completed cycles, no crash, memory flat (growth <= 64 MB).
