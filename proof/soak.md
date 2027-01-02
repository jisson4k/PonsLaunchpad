<!-- Flash v1.5.0 · CI run 53217773331 · job soak -->
# Soak test (v1.5.0 scanner, live endpoints, nonstop)

- Window: 1808.7 s requested 1800 s
- Cycles: 177 · 5.87 cycles/min · crashes: 0
- Cycle duration: avg 10218 ms · p50 10433 ms · p95 13118 ms
- Gap between completed cycles: avg 10235 ms · max 13643 ms · violations > 15 s: 0
- Memory used: start 81 MB · end 97 MB · growth 16 MB
- Greens seen during soak: 0

Assertion: no gap above 15 s between completed cycles, no crash, memory flat (growth <= 64 MB).
