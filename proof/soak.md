<!-- Flash v1.5.0 · CI run 53139038902 · job soak -->
# Soak test (v1.5.0 scanner, live endpoints, nonstop)

- Window: 1809.8 s requested 1800 s
- Cycles: 176 · 5.83 cycles/min · crashes: 0
- Cycle duration: avg 10283 ms · p50 10633 ms · p95 13017 ms
- Gap between completed cycles: avg 10295 ms · max 13509 ms · violations > 15 s: 0
- Memory used: start 84 MB · end 109 MB · growth 25 MB
- Greens seen during soak: 0

Assertion: no gap above 15 s between completed cycles, no crash, memory flat (growth <= 64 MB).
