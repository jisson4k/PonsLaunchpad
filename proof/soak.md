<!-- Flash v1.5.0 · CI run 53222959993 · job soak -->
# Soak test (v1.5.0 scanner, live endpoints, nonstop)

- Window: 1803.7 s requested 1800 s
- Cycles: 176 · 5.85 cycles/min · crashes: 0
- Cycle duration: avg 10248 ms · p50 10551 ms · p95 13124 ms
- Gap between completed cycles: avg 10272 ms · max 13621 ms · violations > 15 s: 0
- Memory used: start 86 MB · end 89 MB · growth 3 MB
- Greens seen during soak: 0

Assertion: no gap above 15 s between completed cycles, no crash, memory flat (growth <= 64 MB).
