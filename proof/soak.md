<!-- Flash v1.5.0 · CI run 53154962397 · job soak -->
# Soak test (v1.5.0 scanner, live endpoints, nonstop)

- Window: 1802.7 s requested 1800 s
- Cycles: 175 · 5.82 cycles/min · crashes: 0
- Cycle duration: avg 10301 ms · p50 10575 ms · p95 12997 ms
- Gap between completed cycles: avg 10316 ms · max 13458 ms · violations > 15 s: 0
- Memory used: start 75 MB · end 112 MB · growth 37 MB
- Greens seen during soak: 0

Assertion: no gap above 15 s between completed cycles, no crash, memory flat (growth <= 64 MB).
