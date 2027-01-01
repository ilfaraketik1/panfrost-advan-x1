const PAGE = 4096;
const BLOCK_SIZE = 8 << 20;
const LZ4_LEGACY_MAGIC = [0x02, 0x21, 0x4c, 0x18] as const;

const MODE_OFFSETS = [0x30698, 0x30710, 0x30788] as const;
const EXT_OFFSETS = [0x3570, 0x12408, 0x211c0] as const;
const CMP_OFFSETS = [0x1940, 0x1950, 0x1960] as const;
const STOCK_CLOCK = [336920, 337053, 336122] as const;
const STOCK_RATE = 852;

const KO_NAME = "panel-fhdp-icnl9922-dsi-vdo-boe678-120hz.ko";
const KO_LEN_510 = 237904;
const KO_LEN_618 = 230032;
export const MIN_REFRESH_HZ = 5;
export const MAX_REFRESH_HZ = 165;
export const MIN_REFRESH_HZ_K618 = 1;
export const MAX_REFRESH_HZ_K618 = 240;

type DiffChunk = readonly [number, string, string];

export interface PanelProfile {
  id: "5.10" | "6.18";
  kernelLabel: "5.10" | "6.18";
  isKernel618: boolean;
  koLen: number;
  modeOffsets: readonly [number, number, number];
  extOffsets: readonly [number, number, number];
  cmpOffsets: readonly [number, number, number];
  diff4: ReadonlyArray<DiffChunk>;
  vt4Offsets: readonly [number, number, number];
  diff5: ReadonlyArray<DiffChunk>;
  v5Offsets: {
    readonly "30": readonly [number, number, number];
    readonly "144": readonly [number, number, number];
  };
  minHz: number;
  maxHz: number;
}

// Binary patch diff to switch Advan X1 ICNL9922 panel module between 3-slot and 4-slot modes.
const ADV_SLOT4_DIFF: ReadonlyArray<readonly [number, string, string]> = [
  [6504, "20", "0f"],
  [6506, "8052", "0014"],
  [12692, "200040f9f30301aa", "f30301aa600240f9"],
  [12712, "2005", "8007"],
  [12728, "e00313aae1", "88fa0039e0"],
  [12734, "14", "13"],
  [12736, "88fa0039", "e10314aa"],
  [12760, "2004", "0006"],
  [12772, "15", "08"],
  [12776, "e00313aae1", "88fa0039e0"],
  [12782, "14", "13"],
  [12784, "95fa0039", "e10314aa"],
  [12808, "2003", "8004"],
  [
    12820,
    "e00313aae10314aa95fa003900000094a80880d2a813c0f260",
    "0808805288fa0039e00313aae10314aa00000094600240f901",
  ],
  [12846, "80526862", "00902100"],
  [
    12851,
    "f9f44f42a9f50b40f9fd7bc3a85e8e5ff8bf2303d5c0035fd6680240f9000000900000",
    "9100000094000300b4f40300aa88ee84528822007908ef84528826007908f38452882a",
  ],
  [12887, "9108", "7900"],
  [12891, "14680240f90000", "940808805288fa"],
  [
    12899,
    "900000009104000014680240f90000009000000091130d40f90000",
    "39e00313aae10314aa00000094a80880d2a813c0f2800080526862",
  ],
  [
    12927,
    "9401000090e403002a210000910287805283338152e0",
    "f9f44f42a9f50b40f9fd7bc3a85e8e5ff8bf2303d5c0",
  ],
  [12950, "13aa0000009460018012e5ffff17", "5fd660018012f9ffff171f2003d5"],
  [223096, "20", "24"],
  [223120, "50", "2c"],
  [223144, "54", "30"],
  [223168, "60", "34"],
  [223176, "13", "1b"],
  [223180, "c5", "f2"],
  [223184, "f007", "0000"],
  [223192, "64", "58"],
  [223200, "15", "1b"],
  [223204, "c5", "f5"],
  [223208, "f007", "0000"],
  [223216, "70", "6c"],
  [223224, "13", "1b"],
  [223228, "c5", "f6"],
  [223232, "6808", "0000"],
  [223248, "1501", "0000"],
  [223252, "c5", "00"],
  [223256, "6808", "0000"],
  [223272, "1b01", "0000"],
  [223276, "f4", "00"],
  [223296, "1301", "0000"],
  [223300, "c5", "00"],
  [223304, "b2", "00"],
  [223320, "1501", "0000"],
  [223324, "c5", "00"],
  [223328, "b2", "00"],
  [223344, "1b01", "0000"],
  [223348, "f3", "00"],
];

const VT4_OFFSETS = [12864, 12872, 12880] as const;

// Binary patch diff to switch Advan X1 ICNL9922 panel module between 3-slot and 5-slot.
const ADV_SLOT5_DIFF: ReadonlyArray<readonly [number, string, string]> = [
  [6500, "c0", "ca"],
  [6504, "20", "0f"],
  [6506, "8052", "0014"],
  [12692, "200040f9f30301aa01", "f30301aa0100009021"],
  [12703, "9021", "912f"],
  [12707, "91000000942005", "940809805288fa"],
  [12715, "b4f403", "390100"],
  [12719, "aa00", "9021"],
  [12723, "9408098052e00313aae10314aa88fa", "912a0000940808805288fa00390100"],
  [12739, "3900", "9021"],
  [12743, "94600240f9010000902100", "91250000940808805288fa"],
  [12755, "9100", "3901"],
  [12759, "942004", "902100"],
  [12763, "b4f403", "912000"],
  [
    12767,
    "aa0000009415088052e00313aae10314aa95fa00390000",
    "940875825288220079887582528826007988798252882a",
  ],
  [12791, "94600240f90100", "790808805288fa"],
  [12799, "9021", "3901"],
  [12803, "9100", "9021"],
  [12807, "942003", "911500"],
  [12811, "b4f40300aa0000", "94883781528822"],
  [12819, "94e00313aae10314aa95fa00390000", "790838815288260079083c8152882a"],
  [12835, "94a8", "7908"],
  [12839, "d2a813c0f26000", "5288fa0039a808"],
  [12847, "52686200f9f44f42a9f50b40", "d2a813c0f2a0008052686200"],
  [12860, "fd7bc3a85e8e5ff8bf2303d5c003", "f44f42a9f50b40f9fd7bc3a85e8e"],
  [
    12875,
    "d6680240f9000000900000009108000014680240f900000090",
    "f8bf2303d5c0035fd660018012f9ffff17f5031eaa600240f9",
  ],
  [12903, "9104000014680240f9", "9460ffffb4f40300aa"],
  [12915, "9000000091130d40f9", "94e00313aae10314aa"],
  [
    12928,
    "01000090e403002a210000910287805283338152e00313aa0000009460018012e5ffff17",
    "a0025fd61f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d5",
  ],
  [222760, "9c", "98"],
  [222784, "a0", "9c"],
  [222808, "a4", "ac"],
  [222816, "1b", "13"],
  [222820, "f2", "c5"],
  [222824, "0000", "f007"],
  [222840, "1b", "15"],
  [222844, "f5", "c5"],
  [222848, "0000", "f007"],
  [222856, "c4", "c0"],
  [222864, "1b", "13"],
  [222868, "f6", "c5"],
  [222872, "0000", "6808"],
  [222880, "cc", "c4"],
  [222888, "13", "15"],
  [222896, "f007", "6808"],
  [222904, "d0", "d4"],
  [222912, "15", "13"],
  [222920, "f0", "78"],
  [222928, "d4", "d8"],
  [222936, "1b", "15"],
  [222940, "f2", "c5"],
  [222944, "0000", "7807"],
  [222952, "e021", "0022"],
  [222960, "1b", "13"],
  [222964, "f5", "c5"],
  [222968, "0000", "6808"],
  [222976, "f421", "0422"],
  [222984, "1b", "15"],
  [222988, "f6", "c5"],
  [222992, "0000", "6808"],
  [223000, "fc21", "6422"],
  [223008, "13", "1b"],
  [223012, "c5", "f2"],
  [223016, "6808", "0000"],
  [223024, "00", "70"],
  [223032, "15", "1b"],
  [223036, "c5", "f5"],
  [223040, "6808", "0000"],
  [223048, "04", "7c"],
  [223060, "f2", "f6"],
  [223080, "1b01", "0000"],
  [223084, "f5", "00"],
  [223104, "1b01", "0000"],
  [223108, "f6", "00"],
  [223128, "1301", "0000"],
  [223132, "c5", "00"],
  [223136, "7807", "0000"],
  [223152, "1501", "0000"],
  [223156, "c5", "00"],
  [223160, "7807", "0000"],
  [223176, "1301", "0000"],
  [223180, "c5", "00"],
  [223184, "f007", "0000"],
  [223200, "1501", "0000"],
  [223204, "c5", "00"],
  [223208, "f007", "0000"],
  [223224, "1301", "0000"],
  [223228, "c5", "00"],
  [223232, "6808", "0000"],
  [223248, "1501", "0000"],
  [223252, "c5", "00"],
  [223256, "6808", "0000"],
  [223272, "1b01", "0000"],
  [223276, "f4", "00"],
  [223296, "1301", "0000"],
  [223300, "c5", "00"],
  [223304, "b2", "00"],
  [223320, "1501", "0000"],
  [223324, "c5", "00"],
  [223328, "b2", "00"],
  [223344, "1b01", "0000"],
  [223348, "f3", "00"],
];

const V5_OFFSETS = {
  "30": [12768, 12776, 12784],
  "144": [12812, 12820, 12828],
} as const;

// Kernel 6.18 Advan X1 ICNL9922 panel module (230032 byte) 3-slot <-> 4-slot diff.
const ADV_SLOT4_DIFF_618: ReadonlyArray<DiffChunk> = [
  [192208, "200040f9f30301aa010000902100009100000094000500b4f40300aa0000009408098052e00313aae10314aa88fa003900000094600240f9010000902100009100000094000400b4f40300aa0000009415088052e00313aae10314aa95fa003900000094600240f9010000902100009100000094000300b4f40300aa00000094e00313aae10314aa95fa003900000094a80880d220008052c813c0f2686a00f9", "f30301aa01000090210000912c0000940809805288fa00390100009021000091270000940808805288fa00390100009021000091220000940808805288fa003901000090210000911d00009488ee84528822007908ef84528826007908f38452882a00790808805288fa0039a80880d220008052c813c0f2686a00f91f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d5"],
  [192388, "680240f9000000900000009108000014680240f9000000900000009104000014680240f90000009000000091130540f900000094e403002a0100009021000091e00313aa02878052833381520000009460018012e6ffff17", "60018012faffff17f5031eaa600240f90000009460ffffb4f40300aa00000094e00313aae10314aa00000094a0025fd61f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d5"],
  [192900, "01030054", "1f2003d5"],
  [217040, "b8", "b4"],
  [217064, "bc", "b8"],
  [217088, "c0", "c8"],
  [217096, "1b010000b90000000000", "13010000730000003806"],
  [217120, "1b010000ba0000000000", "15010000730000003806"],
  [217136, "e0", "dc"],
  [217144, "1b010000bb0000000000", "1301000073000000b006"],
  [217160, "e8", "e0"],
  [217168, "13", "15"],
  [217176, "38", "b0"],
  [217184, "ec", "f0"],
  [217192, "15", "13"],
  [217200, "3806", "c005"],
  [217208, "f0", "f4"],
  [217216, "1b010000b90000000000", "1501000073000000c005"],
  [217232, "fc1a", "741b"],
  [217244, "ba", "b9"],
  [217256, "10", "80"],
  [217268, "bb", "ba"],
  [217280, "18", "8c"],
  [217288, "1301000073000000b006", "1b010000bb0000000000"],
  [217304, "1c", "b8"],
  [217312, "1501000073000000b006", "00000000000000000000"],
  [217328, "20", "b8"],
  [217336, "1b010000b9", "0000000000"],
  [217352, "2c", "b8"],
  [217360, "1b010000ba", "0000000000"],
  [217376, "3c", "b8"],
  [217384, "1b010000bb", "0000000000"],
  [217400, "68", "b8"],
  [217408, "1301000073000000c005", "00000000000000000000"],
  [217424, "6c", "b8"],
  [217432, "1501000073000000c005", "00000000000000000000"],
  [217448, "78", "b8"],
  [217456, "13010000730000003806", "00000000000000000000"],
  [217472, "7c", "b8"],
  [217480, "15010000730000003806", "00000000000000000000"],
  [217496, "88", "b8"],
  [217504, "1301000073000000b006", "00000000000000000000"],
  [217520, "8c", "b8"],
  [217528, "1501000073000000b006", "00000000000000000000"],
  [217544, "94", "b8"],
  [217552, "1b010000bc", "0000000000"],
  [217568, "9c", "b8"],
  [217576, "1301000073000000dd08", "00000000000000000000"],
  [217592, "a0", "b8"],
  [217600, "1501000073000000dd08", "00000000000000000000"],
  [217616, "b0", "b8"],
  [217624, "1b010000aa", "0000000000"],
];

const VT4_OFFSETS_618 = [192284, 192292, 192300] as const;

// Kernel 6.18 Advan X1 ICNL9922 panel module (230032 byte) 3-slot <-> 5-slot diff.
const ADV_SLOT5_DIFF_618: ReadonlyArray<DiffChunk> = [
  [192208, "200040f9f30301aa010000902100009100000094000500b4f40300aa0000009408098052e00313aae10314aa88fa003900000094600240f9010000902100009100000094000400b4f40300aa0000009415088052e00313aae10314aa95fa003900000094600240f9010000902100009100000094000300b4f40300aa00000094e00313aae10314aa95fa003900000094a80880d220008052c813c0f2686a00f9", "f30301aa01000090210000912c0000940809805288fa003901000090210000912700009401000090210000912400009401000090210000912100009488ee84528822007908ef84528826007908f38452882a007901000090210000911800009488378152882200790838815288260079083c8152882a0079a80880d220008052c813c0f2686a00f91f2003d51f2003d51f2003d51f2003d51f2003d51f2003d5"],
  [192388, "680240f9000000900000009108000014680240f9000000900000009104000014680240f90000009000000091130540f9", "60018012faffff17f5031eaa600240f90000009460ffffb4f40300aa000000940808805288fa0039e00313aae10314aa"],
  [192440, "e403002a0100009021000091e00313aa02878052833381520000009460018012e6ffff17", "a0025fd61f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d5"],
  [192884, "00", "0a"],
  [192900, "01030054", "1f2003d5"],
  [217040, "b8", "b4"],
  [217064, "bc", "b8"],
  [217088, "c0", "c8"],
  [217096, "1b010000b90000000000", "13010000730000003806"],
  [217120, "1b010000ba0000000000", "15010000730000003806"],
  [217136, "e0", "d4"],
  [217144, "1b010000bb0000000000", "1301000073000000b006"],
  [217160, "e8", "d8"],
  [217168, "13", "15"],
  [217176, "38", "b0"],
  [217184, "ec", "e0"],
  [217192, "15", "13"],
  [217200, "3806", "c005"],
  [217208, "f0", "e4"],
  [217216, "1b010000b90000000000", "1501000073000000c005"],
  [217232, "fc1a", "041b"],
  [217240, "1b010000ba0000000000", "1301000073000000b006"],
  [217256, "10", "08"],
  [217264, "1b010000bb0000000000", "1501000073000000b006"],
  [217280, "18", "74"],
  [217288, "1301000073000000b006", "1b010000b90000000000"],
  [217304, "1c", "80"],
  [217312, "1501000073000000b006", "1b010000ba0000000000"],
  [217328, "20", "94"],
  [217340, "b9", "bb"],
  [217352, "2c", "b8"],
  [217360, "1b010000ba", "0000000000"],
  [217376, "3c", "b8"],
  [217384, "1b010000bb", "0000000000"],
  [217400, "68", "b8"],
  [217408, "1301000073000000c005", "00000000000000000000"],
  [217424, "6c", "b8"],
  [217432, "1501000073000000c005", "00000000000000000000"],
  [217448, "78", "b8"],
  [217456, "13010000730000003806", "00000000000000000000"],
  [217472, "7c", "b8"],
  [217480, "15010000730000003806", "00000000000000000000"],
  [217496, "88", "b8"],
  [217504, "1301000073000000b006", "00000000000000000000"],
  [217520, "8c", "b8"],
  [217528, "1501000073000000b006", "00000000000000000000"],
  [217544, "94", "b8"],
  [217552, "1b010000bc", "0000000000"],
  [217568, "9c", "b8"],
  [217576, "1301000073000000dd08", "00000000000000000000"],
  [217592, "a0", "b8"],
  [217600, "1501000073000000dd08", "00000000000000000000"],
  [217616, "b0", "b8"],
  [217624, "1b010000aa", "0000000000"],
];

const V5_OFFSETS_618 = {
  "30": [192268, 192276, 192284],
  "144": [192304, 192312, 192320],
} as const;

const KERNEL_510_PROFILE: PanelProfile = {
  id: "5.10",
  kernelLabel: "5.10",
  isKernel618: false,
  koLen: KO_LEN_510,
  modeOffsets: MODE_OFFSETS,
  extOffsets: EXT_OFFSETS,
  cmpOffsets: CMP_OFFSETS,
  diff4: ADV_SLOT4_DIFF,
  vt4Offsets: VT4_OFFSETS,
  diff5: ADV_SLOT5_DIFF,
  v5Offsets: V5_OFFSETS,
  minHz: MIN_REFRESH_HZ,
  maxHz: MAX_REFRESH_HZ,
};

const KERNEL_618_PROFILE: PanelProfile = {
  id: "6.18",
  kernelLabel: "6.18",
  isKernel618: true,
  koLen: KO_LEN_618,
  modeOffsets: [0x2d0d0, 0x2d148, 0x2d1c0],
  extOffsets: [0x250, 0xf008, 0x1ddc0],
  cmpOffsets: [0x2f180, 0x2f178, 0x2f170],
  diff4: ADV_SLOT4_DIFF_618,
  vt4Offsets: VT4_OFFSETS_618,
  diff5: ADV_SLOT5_DIFF_618,
  v5Offsets: V5_OFFSETS_618,
  minHz: MIN_REFRESH_HZ_K618,
  maxHz: MAX_REFRESH_HZ_K618,
};

export function getRefreshLimits(
  ctx?: Pick<VendorBootContext, "isKernel618"> | null,
): { min: number; max: number } {
  return ctx?.isKernel618
    ? { min: MIN_REFRESH_HZ_K618, max: MAX_REFRESH_HZ_K618 }
    : { min: MIN_REFRESH_HZ, max: MAX_REFRESH_HZ };
}

const alignPage = (x: number): number => Math.ceil(x / PAGE) * PAGE;
const readU32 = (b: Uint8Array, o: number): number =>
  (b[o] | (b[o + 1] << 8) | (b[o + 2] << 16) | (b[o + 3] << 24)) >>> 0;
const readU16 = (b: Uint8Array, o: number): number => b[o] | (b[o + 1] << 8);
const writeU32 = (b: Uint8Array, o: number, v: number): void => {
  b[o] = v & 0xff;
  b[o + 1] = (v >>> 8) & 0xff;
  b[o + 2] = (v >>> 16) & 0xff;
  b[o + 3] = (v >>> 24) & 0xff;
};
const writeU16 = (b: Uint8Array, o: number, v: number): void => {
  b[o] = v & 0xff;
  b[o + 1] = (v >>> 8) & 0xff;
};

const hexToBytes = (hex: string): number[] => {
  const out: number[] = [];
  for (let i = 0; i < hex.length; i += 2) {
    out.push(parseInt(hex.slice(i, i + 2), 16));
  }
  return out;
};

const makeSkipSet = (offsets: ReadonlyArray<number>): Set<number> =>
  new Set<number>(offsets.flatMap((o) => [o, o + 1, o + 2, o + 3]));

const PROFILE_SKIP_CACHE = new WeakMap<
  PanelProfile,
  { vt4: Set<number>; v5: Set<number> }
>();

const getSkipSets = (profile: PanelProfile) => {
  let cached = PROFILE_SKIP_CACHE.get(profile);
  if (!cached) {
    cached = {
      vt4: makeSkipSet(profile.vt4Offsets),
      v5: makeSkipSet([...profile.v5Offsets["30"], ...profile.v5Offsets["144"]]),
    };
    PROFILE_SKIP_CACHE.set(profile, cached);
  }
  return cached;
};

const isLz4Legacy = (b: Uint8Array, o: number): boolean =>
  LZ4_LEGACY_MAGIC.every((m, i) => b[o + i] === m);

const extBase = (profile: PanelProfile, slot: number): number => profile.extOffsets[slot] - 0x68;

function lz4Decode(
  src: Uint8Array,
  start: number,
  end: number,
  out: Uint8Array,
  outOffset: number,
): number {
  let i = start;
  let o = outOffset;
  while (i < end) {
    const token = src[i++];
    let litLen = token >> 4;
    if (litLen === 15) {
      let b: number;
      do {
        b = src[i++];
        litLen += b;
      } while (b === 255);
    }
    out.set(src.subarray(i, i + litLen), o);
    i += litLen;
    o += litLen;
    if (i >= end) break;
    const matchOff = src[i] | (src[i + 1] << 8);
    i += 2;
    let matchLen = token & 0x0f;
    if (matchLen === 15) {
      let b: number;
      do {
        b = src[i++];
        matchLen += b;
      } while (b === 255);
    }
    matchLen += 4;
    let p = o - matchOff;
    for (let k = 0; k < matchLen; k++) {
      out[o++] = out[p++];
    }
  }
  return o;
}

function lz4Encode(src: Uint8Array): Uint8Array {
  const n = src.length;
  const out = new Uint8Array(n + ((n / 255) | 0) + 64);
  let op = 0;
  let anchor = 0;
  let i = 0;
  const ht = new Int32Array(1 << 16).fill(-1);

  const emit = (litStart: number, litEnd: number, off: number, matchLen: number) => {
    const ll = litEnd - litStart;
    let token = Math.min(ll, 15) << 4;
    if (matchLen) token |= Math.min(matchLen - 4, 15);
    out[op++] = token;
    if (ll >= 15) {
      let rem = ll - 15;
      while (rem >= 255) {
        out[op++] = 255;
        rem -= 255;
      }
      out[op++] = rem;
    }
    out.set(src.subarray(litStart, litEnd), op);
    op += ll;
    if (matchLen) {
      out[op++] = off & 0xff;
      out[op++] = off >> 8;
      if (matchLen - 4 >= 15) {
        let rem = matchLen - 19;
        while (rem >= 255) {
          out[op++] = 255;
          rem -= 255;
        }
        out[op++] = rem;
      }
    }
  };

  while (i < n - 12) {
    const v = src[i] | (src[i + 1] << 8) | (src[i + 2] << 16) | (src[i + 3] << 24);
    const h = Math.imul(v, 2654435761) >>> 16;
    const r = ht[h];
    ht[h] = i;
    if (
      r >= 0 &&
      i - r <= 65535 &&
      (src[r] | (src[r + 1] << 8) | (src[r + 2] << 16) | (src[r + 3] << 24)) === v
    ) {
      let m = 4;
      const maxLen = n - 5 - i;
      while (m < maxLen && src[r + m] === src[i + m]) m++;
      emit(anchor, i, i - r, m);
      i += m;
      anchor = i;
    } else {
      i++;
    }
  }
  emit(anchor, n, 0, 0);
  return out.slice(0, op);
}

export interface SlotTiming {
  hz: number;
  clock: number;
  ht: number;
  vd: number;
  vss: number;
  vse: number;
  vt: number;
}

export interface PatchedSlotInfo {
  slotLabel: string;
  hz: number;
  vfp: number;
  clock: number;
  dr: number;
}

interface RamdiskEntry {
  size: number;
  off: number;
}

export interface VendorBootContext {
  img: Uint8Array;
  rsz: number;
  dtbsz: number;
  tsz: number;
  en: number;
  es: number;
  bsz: number;
  tOff: number;
  ents: RamdiskEntry[];
  ei: number;
  blocks: Array<[number, number]>;
  big: Uint8Array;
  lens: number[];
  koOff: number;
  ko: Uint8Array;
  cur: [number, number, number];
  isFourSlot: boolean;
  isFiveSlot: boolean;
  slotMode: 3 | 4 | 5;
  curFourHz: number;
  curFiveHz: number;
  hasAvbFooter: boolean;
  profile: PanelProfile;
  kernelLabel: "5.10" | "6.18";
  isKernel618: boolean;
  koLen: number;
}

export interface RefreshPatchResult {
  out: Uint8Array;
  info: PatchedSlotInfo[];
  factor: number;
  isFourSlot: boolean;
  isFiveSlot: boolean;
  slotMode: 3 | 4 | 5;
  orderedHz: number[];
  bootHz: number;
  bootSlotLabel: string;
  hasAvbFooter: boolean;
  kernelLabel: "5.10" | "6.18";
  isKernel618: boolean;
}

export function isFiveSlotModule(
  ko: Uint8Array,
  profile: PanelProfile = KERNEL_510_PROFILE,
): boolean {
  const { v5 } = getSkipSets(profile);
  return profile.diff5.every(([offset, , fiveHex]) => {
    const bytes = hexToBytes(fiveHex);
    return bytes.every((b, k) => v5.has(offset + k) || ko[offset + k] === b);
  });
}

function fromFiveSlot(ko: Uint8Array, profile: PanelProfile): Uint8Array {
  if (isFiveSlotModule(ko, profile)) {
    for (const [offset, threeHex] of profile.diff5) {
      ko.set(hexToBytes(threeHex), offset);
    }
  }
  return ko;
}

export function isFourSlotModule(
  ko: Uint8Array,
  profile: PanelProfile = KERNEL_510_PROFILE,
): boolean {
  if (isFiveSlotModule(ko, profile)) return false;
  const { vt4 } = getSkipSets(profile);
  let matchesThree = true;
  let matchesFour = true;
  for (const [offset, threeHex, fourHex] of profile.diff4) {
    const threeBytes = hexToBytes(threeHex);
    const fourBytes = hexToBytes(fourHex);
    for (let k = 0; k < threeBytes.length; k++) {
      if (vt4.has(offset + k)) continue;
      if (ko[offset + k] !== threeBytes[k]) matchesThree = false;
      if (ko[offset + k] !== fourBytes[k]) matchesFour = false;
    }
  }
  if (matchesFour) return true;
  if (matchesThree) return false;
  throw new Error(
    `Modul panel kernel ${profile.kernelLabel} tidak dikenal (kode tidak cocok dengan 3-slot, 4-slot, atau 5-slot).`,
  );
}

function toFourSlot(ko: Uint8Array, profile: PanelProfile): Uint8Array {
  fromFiveSlot(ko, profile);
  if (!isFourSlotModule(ko, profile)) {
    for (const [offset, , fourHex] of profile.diff4) {
      ko.set(hexToBytes(fourHex), offset);
    }
  }
  return ko;
}

function toThreeSlot(ko: Uint8Array, profile: PanelProfile): Uint8Array {
  fromFiveSlot(ko, profile);
  if (isFourSlotModule(ko, profile)) {
    for (const [offset, threeHex] of profile.diff4) {
      ko.set(hexToBytes(threeHex), offset);
    }
  }
  return ko;
}

export function readFourthSlotHz(
  ko: Uint8Array,
  profile: PanelProfile = KERNEL_510_PROFILE,
): number {
  if (!isFourSlotModule(ko, profile)) return 30;
  const vt = (readU32(ko, profile.vt4Offsets[2]) >>> 5) & 0xffff;
  return Math.round((readU32(ko, profile.modeOffsets[0]) * 1000) / (1108 * vt));
}

export function readFifthSlotHz(
  ko: Uint8Array,
  key: "30" | "144",
  refSlot: 0 | 2,
  profile: PanelProfile = KERNEL_510_PROFILE,
): number {
  const vt = (readU32(ko, profile.v5Offsets[key][2]) >>> 5) & 0xffff;
  return Math.round((readU32(ko, profile.modeOffsets[refSlot]) * 1000) / (1108 * vt));
}

function readSlot(ko: Uint8Array, s: number, profile: PanelProfile): SlotTiming {
  const m = profile.modeOffsets[s];
  const clock = readU32(ko, m);
  const hd = readU16(ko, m + 4);
  const ht = readU16(ko, m + 10);
  const vd = readU16(ko, m + 14);
  const vss = readU16(ko, m + 16);
  const vse = readU16(ko, m + 18);
  const vt = readU16(ko, m + 20);
  if (hd !== 1080 || ht !== 1108 || vd !== 2460) {
    throw new Error("Modul panel tidak dikenal (timing mode tidak cocok).");
  }
  const w = readU32(ko, profile.cmpOffsets[s]);
  if ((w & ~(0xfff << 10)) >>> 0 !== 0x7100001f) {
    throw new Error("Modul panel tidak dikenal (kode pembanding berbeda).");
  }
  const hz = Math.round((clock * 1000) / (ht * vt));
  if (hz !== ((w >>> 10) & 0xfff)) {
    throw new Error(`Slot ${s + 1} tidak konsisten.`);
  }
  const q = extBase(profile, s);
  const pll = readU32(ko, q + 4);
  const dr = readU32(ko, q + 8);
  const dyn = readU32(ko, q + 92);
  if (readU32(ko, profile.extOffsets[s]) !== vss - vd || dr !== dyn || Math.abs(pll * 2 - dr) > 1) {
    throw new Error(`Slot ${s + 1}: ext_params tidak cocok.`);
  }
  return { hz, clock, ht, vd, vss, vse, vt };
}

function setSlot(
  ko: Uint8Array,
  s: number,
  hz: number,
  f: number,
  c: SlotTiming,
  profile: PanelProfile,
): PatchedSlotInfo {
  const vbp = c.vt - c.vse;
  const vsa = c.vse - c.vss;
  const q = extBase(profile, s);
  const vmin = c.vd + vsa + vbp + 32;

  let clock = Math.round(STOCK_CLOCK[s] * f);
  let vt = Math.round((clock * 1000) / (c.ht * hz));
  if (vt < vmin) {
    vt = vmin;
    clock = Math.round((c.ht * vt * hz) / 1000);
  }
  if (vt > 65535) {
    vt = 65535;
    clock = Math.round((c.ht * vt * hz) / 1000);
  }

  const dr = Math.round(STOCK_RATE * f);
  const vse = vt - vbp;
  const vss = vse - vsa;
  const vfp = vss - c.vd;

  if (vt > 65535) {
    throw new Error(
      `Slot ${s + 1}: ${hz} Hz terlalu rendah untuk data rate ini (vtotal ${vt} > 65535).`,
    );
  }

  writeU32(ko, profile.modeOffsets[s], clock);
  writeU16(ko, profile.modeOffsets[s] + 16, vss);
  writeU16(ko, profile.modeOffsets[s] + 18, vse);
  writeU16(ko, profile.modeOffsets[s] + 20, vt);
  writeU32(ko, profile.extOffsets[s], vfp);
  writeU32(ko, q + 4, Math.round(dr / 2));
  writeU32(ko, q + 8, dr);
  writeU32(ko, q + 92, dr);
  writeU32(ko, profile.cmpOffsets[s], (0x7100001f | (hz << 10)) >>> 0);
  return { slotLabel: `Slot ${s + 1}`, hz, vfp, clock, dr };
}

export function analyzeVendorBoot(buf: ArrayBuffer): VendorBootContext {
  const img = new Uint8Array(buf);
  if (img.length < PAGE || String.fromCharCode(...img.subarray(0, 8)) !== "VNDRBOOT") {
    throw new Error("Bukan image vendor_boot (magic VNDRBOOT tidak ditemukan).");
  }
  const ver = readU32(img, 8);
  if (ver !== 4) {
    throw new Error(`Hanya header vendor_boot v4 yang didukung (terdeteksi v${ver}).`);
  }

  const rsz = readU32(img, 24);
  const dtbsz = readU32(img, 2100);
  const tsz = readU32(img, 2112);
  const en = readU32(img, 2116);
  const es = readU32(img, 2120);
  const bsz = readU32(img, 2124);
  const tOff = PAGE + alignPage(rsz) + alignPage(dtbsz);

  const ents: RamdiskEntry[] = [];
  for (let i = 0; i < en; i++) {
    const o = tOff + i * es;
    ents.push({ size: readU32(img, o), off: readU32(img, o + 4) });
  }

  const dec = new TextDecoder();
  const hasAvbFooter =
    img.length >= 64 &&
    String.fromCharCode(...img.subarray(img.length - 64, img.length - 60)) === "AVBf";

  for (let ei = 0; ei < en; ei++) {
    const e = ents[ei];
    const fo = PAGE + e.off;
    if (fo + 4 > img.length || !isLz4Legacy(img, fo)) continue;

    const blocks: Array<[number, number]> = [];
    let p = fo + 4;
    while (p + 4 <= fo + e.size) {
      const sz = readU32(img, p);
      blocks.push([p + 4, sz]);
      p += 4 + sz;
    }

    const big = new Uint8Array(blocks.length * BLOCK_SIZE);
    const lens: number[] = [];
    for (let i = 0; i < blocks.length; i++) {
      const [s, sz] = blocks[i];
      lens.push(lz4Decode(img, s, s + sz, big, i * BLOCK_SIZE) - i * BLOCK_SIZE);
    }

    let pos = 0;
    let koOff = -1;
    let profile: PanelProfile | null = null;
    while (pos + 110 < big.length && dec.decode(big.subarray(pos, pos + 6)) === "070701") {
      const h = (k: number) =>
        parseInt(dec.decode(big.subarray(pos + 6 + 8 * k, pos + 14 + 8 * k)), 16);
      const fsz = h(6);
      const nsz = h(11);
      const name = dec.decode(big.subarray(pos + 110, pos + 109 + nsz));
      const p2 = (pos + 110 + nsz + 3) & ~3;
      if (name.endsWith(KO_NAME)) {
        koOff = p2;
        if (fsz === KO_LEN_618) {
          profile = KERNEL_618_PROFILE;
        } else if (fsz === KO_LEN_510) {
          profile = KERNEL_510_PROFILE;
        } else {
          throw new Error(
            `Ukuran modul ${KO_NAME} tidak dikenal (${fsz} byte; didukung ${KO_LEN_510} untuk 5.10 atau ${KO_LEN_618} untuk 6.18).`,
          );
        }
        break;
      }
      if (name === "TRAILER!!!") break;
      pos = (p2 + fsz + 3) & ~3;
    }

    if (koOff < 0 || !profile) continue;
    const ko = big.slice(koOff, koOff + profile.koLen);
    const cur: [number, number, number] = [
      readSlot(ko, 0, profile).hz,
      readSlot(ko, 1, profile).hz,
      readSlot(ko, 2, profile).hz,
    ];
    const isFiveSlot = isFiveSlotModule(ko, profile);
    const isFourSlot = isFourSlotModule(ko, profile);
    const slotMode: 3 | 4 | 5 = isFiveSlot ? 5 : isFourSlot ? 4 : 3;
    const curFourHz = isFiveSlot
      ? readFifthSlotHz(ko, "30", 0, profile)
      : readFourthSlotHz(ko, profile);
    const curFiveHz = isFiveSlot ? readFifthSlotHz(ko, "144", 2, profile) : 144;

    return {
      img,
      rsz,
      dtbsz,
      tsz,
      en,
      es,
      bsz,
      tOff,
      ents,
      ei,
      blocks,
      big,
      lens,
      koOff,
      ko,
      cur,
      isFourSlot,
      isFiveSlot,
      slotMode,
      curFourHz,
      curFiveHz,
      hasAvbFooter,
      profile,
      kernelLabel: profile.kernelLabel,
      isKernel618: profile.isKernel618,
      koLen: profile.koLen,
    };
  }

  throw new Error(`Modul panel ${KO_NAME} tidak ditemukan di vendor_boot Advan X1 ini.`);
}

/**
 * Patch Advan X1 ICNL9922 vendor_boot.
 * - 3-slot mode: hz = [slot1, slot2, slot3]
 * - 4-slot mode: hz = [slot1, slot2, slot3, slot0] (slot0 is extra low-Hz slot)
 * - 5-slot: hz = [slot1, slot2, slot3, slot0, slot4] (slot0 ~30 Hz, slot4 ~144 Hz)
 * - bootIndex: internal index inside `hz` placed into physical Slot 1 (boot animation), or "auto"
 *   (closest active Hz >= 30 to 60 Hz, fallback highest active Hz).
 */
export function patchVendorBoot(
  ctx: VendorBootContext,
  hz:
    | [number, number, number]
    | [number, number, number, number]
    | [number, number, number, number, number],
  log: (line: string) => void,
  bootIndex: number | "auto" = "auto",
): RefreshPatchResult {
  const profile = ctx.profile;
  const isFiveSlot = hz.length === 5;
  const isFourSlot = hz.length === 4;
  const slotMode: 3 | 4 | 5 = isFiveSlot ? 5 : isFourSlot ? 4 : 3;

  if (new Set(hz).size !== hz.length) {
    throw new Error("Semua angka refresh rate harus berbeda satu sama lain.");
  }
  if (hz.some((h) => !Number.isInteger(h) || h < profile.minHz || h > profile.maxHz)) {
    throw new Error(
      `Refresh rate kernel ${profile.kernelLabel} harus bilangan bulat antara ${profile.minHz} sampai ${profile.maxHz} Hz.`,
    );
  }

  const slotName = (idx: number): string => {
    if (idx === 3) return "Slot 0";
    if (idx === 4) return "Slot 4";
    return `Slot ${idx + 1}`;
  };

  let bootInternalIdx = 0;
  if (bootIndex === "auto") {
    let bestDist = Infinity;
    for (let i = 0; i < hz.length; i++) {
      const h = hz[i];
      if (h >= 30) {
        const d = Math.abs(h - 60);
        if (d < bestDist) {
          bestDist = d;
          bootInternalIdx = i;
        }
      }
    }
    if (bestDist === Infinity) {
      for (let i = 1; i < hz.length; i++) {
        if (hz[i] > hz[bootInternalIdx]) bootInternalIdx = i;
      }
    }
  } else {
    if (!Number.isInteger(bootIndex) || bootIndex < 0 || bootIndex >= hz.length) {
      throw new Error("Slot mode boot harus salah satu slot yang aktif.");
    }
    bootInternalIdx = bootIndex;
  }

  const bootHz = hz[bootInternalIdx];
  const bootSlotLabel = slotName(bootInternalIdx);
  const hwHz = [...hz];
  if (bootInternalIdx !== 0) {
    const tmp = hwHz[0];
    hwHz[0] = hwHz[bootInternalIdx];
    hwHz[bootInternalIdx] = tmp;
    log(`Mode boot (animasi boot): ${bootHz} Hz (${bootSlotLabel} ditukar ke Slot 1 fisik panel)`);
  } else {
    log(`Mode boot (animasi boot): ${bootHz} Hz (${bootSlotLabel} → Slot 1 fisik panel)`);
  }

  if (
    profile.isKernel618 &&
    isFiveSlot &&
    !(hwHz[2] > hwHz[0] && hwHz[2] > hwHz[1] && hwHz[4] > hwHz[2])
  ) {
    throw new Error(
      "Kernel 6.18 (5 slot): Slot 3 fisik harus lebih tinggi dari Slot 1 & Slot 2 fisik, dan Slot 4 tambahan (tertinggi) harus di atas Slot 3 fisik.",
    );
  }

  const { img, lens, blocks, ents, ei } = ctx;
  const big = ctx.big.slice();
  let ko: Uint8Array;
  let factor = 1;
  let baseInfo: PatchedSlotInfo[];
  let slot0Info: PatchedSlotInfo | null = null;
  let slot4Info: PatchedSlotInfo | null = null;

  if (isFiveSlot) {
    ko = ctx.ko.slice();
    fromFiveSlot(ko, profile);
    if (isFourSlotModule(ko, profile)) {
      for (const [offset, threeHex] of profile.diff4) {
        ko.set(hexToBytes(threeHex), offset);
      }
    }
    for (const [offset, , fiveHex] of profile.diff5) {
      ko.set(hexToBytes(fiveHex), offset);
    }

    const cs = [0, 1, 2].map((x) => readSlot(ko, x, profile));
    const refs = [0, 1, 2, 0, 2] as const;
    hwHz.forEach((h, i) => {
      const s = refs[i];
      const c = cs[s];
      const need =
        (c.ht * (c.vd + (c.vt - c.vse) + (c.vse - c.vss) + 32) * h) / (STOCK_CLOCK[s] * 1000);
      if (need > 1.0005 && need > factor) {
        factor = need;
      }
    });

    baseInfo = hwHz.slice(0, 3).map((h, x) => setSlot(ko, x, h, factor, cs[x], profile));

    const writeExtra = (key: "30" | "144", idx: 3 | 4, label: string): PatchedSlotInfo => {
      const s = refs[idx];
      const c = cs[s];
      const h = hwHz[idx];
      const clock = readU32(ko, profile.modeOffsets[s]);
      const vbp = c.vt - c.vse;
      const vsa = c.vse - c.vss;
      const vt = Math.round((clock * 1000) / (c.ht * h));
      const vse = vt - vbp;
      const vss = vse - vsa;
      if (vss - c.vd < 32 || vt > 65535) {
        throw new Error(`${label}: ${h} Hz di luar batas timing (VFP ${vss - c.vd}, vtotal ${vt}).`);
      }
      const vals = [vss, vse, vt] as const;
      vals.forEach((v, k) => {
        writeU32(ko, profile.v5Offsets[key][k], (0x52800008 | (v << 5)) >>> 0);
      });
      return {
        slotLabel: label,
        hz: h,
        vfp: vss - c.vd,
        clock,
        dr: readU32(ko, extBase(profile, s) + 8),
      };
    };

    slot0Info = writeExtra("30", 3, "Slot 0");
    slot4Info = writeExtra("144", 4, "Slot 4");
  } else {
    ko = (isFourSlot ? toFourSlot : toThreeSlot)(ctx.ko.slice(), profile);
    const cs = [0, 1, 2].map((x) => readSlot(ko, x, profile));

    hwHz.forEach((h, i) => {
      const x = i === 3 ? 0 : i;
      const c = cs[x];
      const need =
        (c.ht * (c.vd + (c.vt - c.vse) + (c.vse - c.vss) + 32) * h) / (STOCK_CLOCK[x] * 1000);
      if (need > 1.0005 && need > factor) {
        factor = need;
      }
    });

    baseInfo = hwHz.slice(0, 3).map((h, x) => setSlot(ko, x, h, factor, cs[x], profile));

    if (isFourSlot) {
      const m = cs[0];
      const h = hwHz[3];
      const first = baseInfo[0];
      const vbp = m.vt - m.vse;
      const vsa = m.vse - m.vss;
      const vt = Math.round((first.clock * 1000) / (m.ht * h));
      const vse = vt - vbp;
      const vss = vse - vsa;
      if (vss - m.vd < 32 || vt > 65535) {
        throw new Error(`Slot 0: ${h} Hz di luar batas timing (VFP ${vss - m.vd}, vtotal ${vt}).`);
      }
      const vals = [vss, vse, vt] as const;
      vals.forEach((v, k) => {
        writeU32(ko, profile.vt4Offsets[k], (0x52800008 | (v << 5)) >>> 0);
      });
      slot0Info = { slotLabel: "Slot 0", hz: h, vfp: vss - m.vd, clock: first.clock, dr: first.dr };
    }
  }

  let firstDiff = -1;
  let lastDiff = -1;
  for (let i = 0; i < profile.koLen; i++) {
    if (ko[i] !== ctx.ko[i]) {
      if (firstDiff < 0) firstDiff = i;
      lastDiff = i;
    }
  }
  if (firstDiff < 0) {
    throw new Error("Tidak ada perubahan pada modul panel (mode dan nilai Hz sama dengan input).");
  }

  big.set(ko, ctx.koOff);
  const t0 = Math.floor((ctx.koOff + firstDiff) / BLOCK_SIZE);
  const t1 = Math.floor((ctx.koOff + lastDiff) / BLOCK_SIZE);
  const parts: Uint8Array[] = [];

  blocks.forEach(([s, sz], i) => {
    if (i >= t0 && i <= t1) {
      const raw = big.subarray(i * BLOCK_SIZE, i * BLOCK_SIZE + lens[i]);
      const compressed = lz4Encode(raw);
      const check = new Uint8Array(BLOCK_SIZE);
      const decodedLen = lz4Decode(compressed, 0, compressed.length, check, 0);
      if (decodedLen !== raw.length) {
        throw new Error(`Verifikasi kompresi LZ4 gagal pada blok ${i} (panjang beda).`);
      }
      for (let k = 0; k < raw.length; k++) {
        if (check[k] !== raw[k]) {
          throw new Error(`Verifikasi kompresi LZ4 gagal pada blok ${i} (offset ${k}).`);
        }
      }
      log(`Blok ${i}: ${sz.toLocaleString()} → ${compressed.length.toLocaleString()} byte (LZ4 verified)`);
      parts.push(compressed);
    } else {
      parts.push(img.subarray(s, s + sz));
    }
  });

  const fragLen = 4 + parts.reduce((acc, p) => acc + 4 + p.length, 0);
  const frag = new Uint8Array(fragLen);
  frag.set(LZ4_LEGACY_MAGIC, 0);
  let offset = 4;
  for (const part of parts) {
    writeU32(frag, offset, part.length);
    frag.set(part, offset + 4);
    offset += 4 + part.length;
  }

  const delta = frag.length - ents[ei].size;
  const newRsz = ctx.rsz + delta;
  const pf = PAGE + ents[ei].off;
  const out = new Uint8Array(img.length);

  out.set(img.subarray(0, PAGE));
  writeU32(out, 24, newRsz);
  out.set(img.subarray(PAGE, pf), PAGE);
  out.set(frag, pf);

  const after = ents[ei].off + ents[ei].size;
  out.set(img.subarray(PAGE + after, PAGE + ctx.rsz), PAGE + after + delta);

  const dtbOld = PAGE + alignPage(ctx.rsz);
  const dtbNew = PAGE + alignPage(newRsz);
  out.set(img.subarray(dtbOld, dtbOld + ctx.dtbsz), dtbNew);

  const tableOld = ctx.tOff;
  const tableNew = dtbNew + alignPage(ctx.dtbsz);
  const tab = img.slice(tableOld, tableOld + ctx.tsz);
  for (let i = 0; i < ctx.en; i++) {
    const q = i * ctx.es;
    if (i === ei) {
      writeU32(tab, q, frag.length);
    } else if (ents[i].off >= after) {
      writeU32(tab, q + 4, ents[i].off + delta);
    }
  }
  out.set(tab, tableNew);

  if (ctx.bsz) {
    const bootCfgOld = tableOld + alignPage(ctx.tsz);
    out.set(img.subarray(bootCfgOld, bootCfgOld + ctx.bsz), tableNew + alignPage(ctx.tsz));
  }

  const end = tableNew + alignPage(ctx.tsz) + (ctx.bsz ? alignPage(ctx.bsz) : 0);
  const maxEnd = img.length - (ctx.hasAvbFooter ? PAGE : 0);
  if (end > maxEnd) {
    throw new Error("Ukuran image hasil melebihi kapasitas partisi vendor_boot.");
  }

  if (ctx.hasAvbFooter) {
    const ft = img.length - 64;
    const inDv = new DataView(img.buffer, img.byteOffset, img.byteLength);
    const vbmetaOff = inDv.getUint32(ft + 24, false);
    const vbmetaSize = inDv.getUint32(ft + 32, false);
    if (vbmetaOff + vbmetaSize > img.length || end + vbmetaSize > img.length - PAGE) {
      throw new Error("Image hasil tidak muat untuk menyalin blok AVB vbmeta.");
    }
    out.set(img.subarray(img.length - PAGE), img.length - PAGE);
    out.set(img.subarray(vbmetaOff, vbmetaOff + vbmetaSize), end);
    const outDv = new DataView(out.buffer, out.byteOffset, out.byteLength);
    outDv.setUint32(ft + 16, end, false);
    outDv.setUint32(ft + 24, end, false);
  }

  log(
    `Ukuran image tetap ${out.length.toLocaleString()} byte (footer AVB ${ctx.hasAvbFooter ? "dipertahankan & vbmeta diselaraskan" : "tidak ada"})`,
  );

  const orderedInfo =
    isFiveSlot && slot0Info && slot4Info
      ? [
          slot0Info,
          { ...baseInfo[0], slotLabel: "Slot 1 (boot)" },
          { ...baseInfo[1], slotLabel: "Slot 2" },
          { ...baseInfo[2], slotLabel: "Slot 3" },
          slot4Info,
        ]
      : isFourSlot && slot0Info
        ? [
            slot0Info,
            { ...baseInfo[0], slotLabel: "Slot 1 (boot)" },
            { ...baseInfo[1], slotLabel: "Slot 2" },
            { ...baseInfo[2], slotLabel: "Slot 3" },
          ]
        : [
            { ...baseInfo[0], slotLabel: "Slot 1 (boot)" },
            baseInfo[1],
            baseInfo[2],
          ];
  const orderedHz = isFiveSlot
    ? [hwHz[3], hwHz[0], hwHz[1], hwHz[2], hwHz[4]]
    : isFourSlot
      ? [hwHz[3], hwHz[0], hwHz[1], hwHz[2]]
      : [hwHz[0], hwHz[1], hwHz[2]];

  return {
    out,
    info: orderedInfo,
    factor,
    isFourSlot,
    isFiveSlot,
    slotMode,
    orderedHz,
    bootHz,
    bootSlotLabel,
    hasAvbFooter: ctx.hasAvbFooter,
    kernelLabel: profile.kernelLabel,
    isKernel618: profile.isKernel618,
  };
}

export { KO_NAME, KO_LEN_510, KO_LEN_618, KERNEL_510_PROFILE, KERNEL_618_PROFILE };
