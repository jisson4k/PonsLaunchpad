<!-- Flash v1.5.0 · CI run 53232754112 · job soak -->
# Soak test (v1.5.0 scanner, live endpoints, nonstop)

- Window: 1809.2 s requested 1800 s
- Cycles: 176 · 5.84 cycles/min · crashes: 0
- Cycle duration: avg 10279 ms · p50 10662 ms · p95 12845 ms
- Gap between completed cycles: avg 10292 ms · max 13411 ms · violations > 15 s: 0
- Memory used: start 74 MB · end 93 MB · growth 19 MB
- Greens seen during soak: 0

Assertion: no gap above 15 s between completed cycles, no crash, memory flat (growth <= 64 MB).
