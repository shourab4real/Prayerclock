How Tablet 2's finger circle learned what a circle is (app/assets/hands). Nothing here goes into the apps.

- `move.ts` is the source of `move.wasm` (AssemblyScript): `asc move.ts -o move.wasm --optimize --optimizeLevel 3 --shrinkLevel 0 --enable simd --runtime stub --noAssert --initialMemory 16`
- `bvh.js` draws recorded people (CMU motion capture, BVH files) as simple grey camera pictures; `synth.js` lets one arm draw circles, near and far, slow and quick, or something that only looks a bit like it.
- `feat.js` runs `orbit.js` over them and writes down what it measures; `train.py` and `train2.py` collect that; `final4.py` teaches the judge; `export3.py` writes `learned.js`.
- The paths inside are those of the workshop they were made in (`/tmp/f3d`).
