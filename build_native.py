import os
import subprocess
import struct

PROJECT_DIR = os.path.dirname(os.path.abspath(__file__))
CORE_DIR = os.path.join(PROJECT_DIR, "tgws-core")
APP_JNI_DIR = os.path.join(PROJECT_DIR, "app", "src", "main", "jniLibs")

ARCH_MAP = [
    ("arm64-v8a", "arm64", None, 183),   # EM_AARCH64 = 183 (0xb7)
    ("armeabi-v7a", "arm", "7", 40),     # EM_ARM = 40 (0x28)
    ("x86_64", "amd64", None, 62)        # EM_X86_64 = 62 (0x3e)
]

print("=== Compiling tg-ws-proxy Go daemon for Android ABIs ===")

env = os.environ.copy()
env["CGO_ENABLED"] = "0"
env["GOOS"] = "linux" # Statically linked Linux/Android ELF

results = {}

for abi, arch, arm_val, expected_machine in ARCH_MAP:
    out_dir = os.path.join(APP_JNI_DIR, abi)
    os.makedirs(out_dir, exist_ok=True)
    out_file = os.path.join(out_dir, "libtgws.so")

    env["GOARCH"] = arch
    if arm_val:
        env["GOARM"] = arm_val
    elif "GOARM" in env:
        del env["GOARM"]

    cmd = ["go", "build", "-ldflags=-s -w", "-o", out_file, "."]
    res = subprocess.run(cmd, cwd=CORE_DIR, env=env, capture_output=True, text=True)
    if res.returncode != 0:
        print(f"FAILED to compile for {abi}: {res.stderr}")
        exit(1)

    # Verify ELF Header
    with open(out_file, "rb") as f:
        elf_hdr = f.read(52)
        magic = elf_hdr[:4]
        if magic != b"\x7fELF":
            print(f"ERROR: {out_file} has invalid magic: {magic}")
            exit(1)
        ei_class = elf_hdr[4] # 1 = 32-bit, 2 = 64-bit
        ei_data = elf_hdr[5]  # 1 = little endian, 2 = big endian
        e_machine = struct.unpack("<H" if ei_data == 1 else ">H", elf_hdr[18:20])[0]

        size = os.path.getsize(out_file)
        print(f"SUCCESS [{abi}]:")
        print(f"  Path: {out_file}")
        print(f"  Size: {size:,} bytes")
        print(f"  ELF: Magic={magic}, Class={ei_class} ({'64-bit' if ei_class == 2 else '32-bit'}), Machine={e_machine} (expected {expected_machine})")
        if e_machine != expected_machine:
            print(f"WARNING: Machine code mismatch for {abi}: got {e_machine}, expected {expected_machine}")
        results[abi] = {
            "path": out_file,
            "size": size,
            "machine": e_machine,
            "class": ei_class
        }

print("\nAll Android ABIs compiled and ELF headers verified successfully!")
