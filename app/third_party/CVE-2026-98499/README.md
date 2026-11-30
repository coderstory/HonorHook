# CVE-2026-98499 — HID/wacom OOB read (shell-only info leak)

**This repository contains a proof of concept only: it demonstrates the OOB read
primitive of CVE-2026-98499 and leaks the KASLR slide plus the `uhid_device`
heap base. It contains no write primitive and no privilege escalation, and it
makes no claim of portability to other devices or kernels.** The three runtime
conditions below are all required.

The bug: `wacom_wac_pen_serial_enforce()` loops to `field->maxusage` (pre-fix)
and calls `hid_field_extract()` with `report_offset + j * report_size`, walking
past the received report. A descriptor that declares many usages against
`Report Count = 1` turns the loop into a kernel heap OOB read; the extracted
value reaches userspace as an `MSC_SERIAL` input event.

## Runtime requirements

1. `/dev/uhid` is writable by the calling uid (on the tested device the shell
   user has the `uhid` group and SELinux allows the write ABI).
2. The `wacom` HID driver binds to the offered device. The descriptor must
   contain:
   - a `HID_DG_PEN` (0x0D0002) application collection,
   - a `HID_DG_STYLUS` (0x0D0020) physical collection,
   - a `HID_DG_TOOLSERIALNUMBER` (0x0D005B) usage — this sets
     `WACOM_QUIRK_TOOLSERIAL` in `wacom_input_mapping()` and maps `MSC_SERIAL`.
3. `Usage Minimum` / `Usage Maximum` must use **2-byte items** (`0x1A`/`0x2A`).
   The 1-byte forms (`0x19`/`0x29`) silently truncate the usage list and the
   OOB field is never created.

The PoC builds the descriptor at runtime; the usage index selects the read
offset (see `docs/analysis.md`).

## Tested environment

| Item | Value |
|---|---|
| Device | Android 16, arm64 (vendor kernel based on Linux 6.12.58) |
| Kernel | Linux 6.12.58 (vendor build) |
| SELinux | Enforcing |
| Caller | `shell` (uid 2000), no root |
| Fix | absent (upstream `9aa237cf6649`, stable `eaa7d29341ef`) |
| CVE | CVE-2026-98499, CVSS 3.1 8.1 HIGH |

## Build and run

```bash
make
adb push build/poc /data/local/tmp/
adb shell chmod 755 /data/local/tmp/poc
adb shell /data/local/tmp/poc
```

No root and no `su` are used. The PoC creates the uhid device, sends reports,
scans `/dev/input/event*` (nodes that are not readable are skipped), and reads
the `MSC_SERIAL` value.

## Expected output

```
waitq.next  = 0xffffff894c495178  [OK: kernel heap pointer]
uhid_device = 0xffffff894c494000  [OK: page-aligned]
worker.func = 0xffffffd0ebaa4a74  [OK: kernel text pointer]
slide       = 0x000000106ac00000  [OK: 2MB aligned]
```

Validation rules:

- heap and text pointers must have the kernel form (`value >> 48 == 0xffff`);
- `slide = worker.func - LINKED_UHID_ADD_WORKER` must be 2 MB aligned;
- on failure the PoC prints `[WARN]` and the three descriptor conditions to
  check. `LINKED_UHID_ADD_WORKER` is the link-time address for the tested build
  (`0xffffffc080ea4a74`); override with `-DLINKED_UHID_ADD_WORKER=0x...` for a
  different vmlinux.

## Scope

What this proves:
- the OOB read is reachable from an unprivileged shell process with no physical
  HID hardware;
- the leaked value is delivered to userspace (`/dev/input/eventN`);
- KASLR slide and the `uhid_device` heap base are recoverable.

What is missing for an exploit:
- a write primitive. `wacom_wac_pen_serial_enforce()` is read-only; the leaked
  `uhid_device` base is useful for same-object/adjacent-object work but is not
  itself a write. Any end-to-end chain needs a separate primitive.

## Related findings

The same HID fix batch contains `HID: magicmouse: prevent unbounded recursion
in magicmouse_raw_event()` (CVE-2026-80783). It is a stack-overflow DoS, not an
info leak or a write, and is not packaged as a separate repository.

## References

- CVE-2026-98499 (NVD, CVSS 8.1 HIGH, published 2026-10-18)
- upstream `9aa237cf66495b2426ddde8532e9b08a0ed83aaa`
- stable `eaa7d29341ef4b91e84ad097562982288a7c376c`
- raw logs: private research notes (not published)

## Donate

If this work helped you, you can buy the author a drink:

<img src="assets/donate.jpg" width="320" alt="donate QR code">
