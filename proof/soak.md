<!-- Flash v1.5.0 · CI run 53160229368 · job soak -->
# Soak test (v1.5.0 scanner, live endpoints, nonstop)

- Window: 1803.2 s requested 1800 s
- Cycles: 175 · 5.82 cycles/min · crashes: 0
- Cycle duration: avg 10304 ms · p50 10775 ms · p95 12954 ms
- Gap between completed cycles: avg 10329 ms · max 13834 ms · violations > 15 s: 0
- Memory used: start 112 MB · end 121 MB · growth 9 MB
- Greens seen during soak: 0

Assertion: no gap above 15 s between completed cycles, no crash, memory flat (growth <= 64 MB).
