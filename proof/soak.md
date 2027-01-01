<!-- Flash v1.5.0 · CI run 53149932627 · job soak -->
# Soak test (v1.5.0 scanner, live endpoints, nonstop)

- Window: 1808.1 s requested 1800 s
- Cycles: 174 · 5.77 cycles/min · crashes: 0
- Cycle duration: avg 10391 ms · p50 10993 ms · p95 13509 ms
- Gap between completed cycles: avg 10416 ms · max 14710 ms · violations > 15 s: 0
- Memory used: start 86 MB · end 87 MB · growth 1 MB
- Greens seen during soak: 0

Assertion: no gap above 15 s between completed cycles, no crash, memory flat (growth <= 64 MB).
