<!-- Flash v1.6.0 · CI run 53288846052 · job soak -->
# Soak test (v1.5.0 scanner, live endpoints, nonstop)

- Window: 1810.1 s requested 1800 s
- Cycles: 139 · 4.61 cycles/min · crashes: 0
- Cycle duration: avg 13022 ms · p50 13134 ms · p95 13964 ms
- Gap between completed cycles: avg 13012 ms · max 14284 ms · violations > 15 s: 0
- Memory used: start 120 MB · end 143 MB · growth 23 MB
- Greens seen during soak: 0

Assertion: no gap above 15 s between completed cycles, no crash, memory flat (growth <= 64 MB).
