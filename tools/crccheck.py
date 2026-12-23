#!/usr/bin/env python3
"""Compare CI-built CRCs with the phone's real export table (ref/phone.symvers,
extracted from the running kernel's __ksymtab/__kcrctab). Fails unless every
symbol the module imports exists on the phone with the identical CRC."""
import sys, subprocess
phone = {}
for l in open(sys.argv[1]):
    c, n = l.split()[:2]; phone[n] = int(c, 16)
built = {}
for l in open(sys.argv[2]):
    p = l.split('\t'); built[p[1]] = int(p[0], 16)
common = [n for n in phone if n in built]
diff = sorted(n for n in common if phone[n] != built[n])
print(f"kernel exports: phone {len(phone)}, ci {len(built)}, common {len(common)}, crc mismatch {len(diff)}")
print("only on phone:", sorted(set(phone) - set(built))[:40])
print("only in ci:", sorted(set(built) - set(phone))[:40])
print("first mismatches:", diff[:60])
bad = 0
out = subprocess.run(["modprobe", "--dump-modversions", sys.argv[3]], capture_output=True, text=True, check=True).stdout
imports = [l.split() for l in out.splitlines() if l.strip()]
for crc, name in imports:
    if name not in phone:
        print(f"MISSING on phone: {name}"); bad += 1
    elif int(crc, 16) != phone[name]:
        print(f"CRC MISMATCH: {name} module {crc} phone {phone[name]:#x}"); bad += 1
print(f"module imports: {len(imports)}, bad: {bad}")
sys.exit(1 if bad else 0)
