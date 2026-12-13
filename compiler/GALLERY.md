# The format gallery: what the Ada backend needs for the 192 formats of `kaitai_struct_formats`

Produced on 2026-12-13 for the way to 1.0.0, from the compiler of commit 204a57e (the tip of `main`; the numbers of the
survey are those of `SURVEY.md`, "The gallery") and the checkout of `kaitai_struct_formats` at commit 8d8353c. It is an
inventory: it changes no generator and no library. It answers three questions for the maintainer: which of the 119
formats (121 with `--read-write`) that the backend rejects need which construct, in which order the constructs free the
most formats, and how much the generated parsers that exist agree with the Python target. Numbers come from runs that
are kept (the directory of the run is named in each section); what is an estimate says so.

The first step of "What to do first" is done since: `SURVEY.md`, "After 0.7.0: `_root._io` in a nested type". The
numbers below are those before it.

| | plain | `--read-write` |
|---|---|---|
| generated | 73 | 71 |
| rejected by the Ada backend | 119 | 121 |
| failed before the backend, crashed | 0 | 0 |

The summary, with the sections that justify it:

- **The 119 rejected formats fall into 33 groups of constructs.** 43 of the formats have one group only, 39 two, 37
  three or more; the compiler shows the first message of the first group only, so the 119 messages of `SURVEY.md` give
  18 groups and the other 15 are found only below the first reject (section "Groups").
- **Eight constructs free 44 percent of the formats, in this order:** `ROOT`, `OUT_NOTPASS`, `INST_TYPE_DEP`,
  `INST_EXPR`, `INST_NESTED`, `OUT_IO`, `CYC_SWITCH`, `CYC_LATE`. They free 52 of the 119 formats (section "What to do
  first"). The first step, `_root._io` in a type that is not the top-level type, is a small change that frees 8 formats
  alone and has a surprising edge: `docs/codegen.md` says `_root._io.size` is accepted, and in a nested type it is
  rejected.
- **The Python comparison of the generated parsers that have an input** (35 of the 73; 36 have an input, `wmf` cannot be
  compared because the Python target generates a syntax error for it) finds no difference of the parse, of the
  setters and of the builders. It finds one of `Write`: `network/hccap` is written without the bytes of a parse
  instance that reads the window of a field, a documented limit that no format of the suite shows (section "Comparison
  with the Python target").
- **`image/gif` has two kinds of unproved check, `image/webp` and `image/wmf` a flow warning.** Each is reduced below
  (to a few lines of description, except the `Same_Window` assertion of `gif`, whose cause is not isolated), with what
  a fix would have to do. None is fixed here.

## Method

- **The corpus.** The 192 descriptions of `kaitai_struct_formats` at 8d8353c (22 directories). The compiler is the
  backend of this repository as it is on `main` (commit 204a57e), built by `scripts/build-compiler.sh`; every format is
  given to it with `-I` the root of the gallery (so that the absolute imports `/common/...` are found), once plain and
  once with `--read-write` (`kaitai-struct-compiler -t ada`). The result is 73 generated and 119 rejected, 71 and 121
  with the option, the numbers of `SURVEY.md`. A format that imports a rejected description is rejected too, so a reason
  can sit in an import (`common/riff`, `common/bcd`, `common/vlq_base128_*`, ...); a reason that was found in an
  imported file counts for the importing format, and 9 formats are rejected only through an import
  (`executable/mach_o_fat`, `image/jpeg`, `media/standard_midi_file`, `network/ethernet_frame`, `network/ipv4_packet`,
  `network/ipv6_packet`, `network/pcap`, `network/rtpdump`, `network/some_ip/some_ip_container`).
- **Why the first message is not enough.** The backend raises a rejection as an error with a path in the description
  (`/types/T/seq/N`, `/types/T/instances/I`) and goes on with the next attribute, type or pass, so one run names several
  places, but never all: it stops at the first reject inside an attribute and, for some checks, inside a type or a pass.
  The path does not say which file it is in (it reads "(main)" for a class of an import too). A format that is rejected
  for a construct that appears early hides what comes after it.
- **The reduction.** To find all reasons, a program (a Python script in the scratch directory of the run, not part of
  the repository) copies the description with the files it imports and repeats: compile; take the messages; find the
  attribute that carries a message (bisecting over the attributes that carry that message, neutralising a prefix of
  them); find the keys of that attribute that carry the reason (removing one at a time); apply the least destructive
  change that removes the message, and compile again; until the description generates or no change removes the message.
  A change is, in this order, an expression-level one (a reference to `_root` or `_parent` becomes `0`, a subscript
  becomes `0`, a literal above `S64` becomes `0`, a float division becomes a multiplication), then the removal or
  simplification of keys of the attribute (`type`, `if`, `repeat`, `size`, `io`, `pos`, `switch-on`, ...), and as the
  last resort the removal of the attribute. Every step is recorded (the message, the place, the keys, the original and
  the reduced value). The messages are then classed into the groups by the text of the message (a table of 36 patterns;
  no message of the 119 formats is left without a group). The reduced descriptions of the formats that did generate were
  not compared with the originals for anything but this: they say which constructs had to go.
- **The groups of the suite.** `SURVEY.md`, "Rejected", has the 32 formats of the test suite that are rejected, in 21
  reasons. A group of the gallery is mapped to those where the construct is the same (the column "Suite" of the table of
  groups); the others are new.
- **The cover.** For every format the set of its groups is known. "Frees alone" of a group is the number of formats
  whose set is that group only. A greedy cover picks the group that frees the most formats that are not yet free (a
  format is free when all its groups are picked), ties by the number of formats that have the group, then by name; the
  result is a recommended order and the cumulative number of formats. It is a heuristic (the optimal order of a set
  cover is not computed), and it counts a format as free when all groups that the reduction found are removed, which is
  a lower bound for what must change: see "Limits".
- **Effort and fit** of a group are estimates from reading `AdaClassCompiler.scala`, `AdaTranslator.scala` and
  `docs/codegen.md`: no change was tried. "Fit" says whether the construct fits the zero-copy model of the generated
  code (a parse that keeps no element and no copy of the bytes), needs the planned variant with heap storage, or is a
  limit of the design. The sizes are small (a case in the translator or a rule in the compiler), medium (a new kind of
  generated code in one place) and large (a new design for the construct, or the heap variant).
- **Python and the counts.** The comparison runs `scripts/diff-python.sh` over the generated formats for which an input
  exists or can be made; the counts of setters and builders are made from the generated `--read-write` packages of the
  71 formats. Both are described in their sections.

## The 192 formats

One row per format. "Plain" and "`--read-write`" are the result of the backend. A generated format is "not clean" when a
run of `scripts/survey.sh --prove` of it gives a message (see "The three formats that are not clean"). For a rejected
format the last column names the groups with the number of places (attributes) of the description in which the group was
found, all of them, not only the one the compiler names first. "(at least)" marks the 16 formats whose reduction did not
end with a description that generates (the groups are those found before it stopped: more can follow), "(only in an
import)" the 9 formats whose every reason is in an imported file. The groups are explained in the next section.

| Format | Plain | `--read-write` | Reasons (group, number of places) |
|---|---|---|---|
| `3d/gltf_binary` | generated | generated | - |
| `archive/android_bootldr_asus` | generated | generated | - |
| `archive/android_bootldr_huawei` | rejected | rejected | `ROOT` |
| `archive/android_bootldr_qcom` | rejected | rejected | `OUT_NOTPASS` |
| `archive/android_dto` | rejected | rejected | `ROOT` |
| `archive/android_img` | generated | generated | - |
| `archive/android_sparse` | rejected | rejected | `OUT_NOTPASS`, `SWITCH_MIXED` |
| `archive/cpio_old_le` | generated | rejected (`contents` with a condition) | `CONTENTS_IF` (only with the option) |
| `archive/gzip` | generated | generated | - |
| `archive/lzh` | generated | generated | - |
| `archive/mozilla_mar` | rejected | rejected | `ROOT` |
| `archive/phar_without_stub` | rejected | rejected | `CYC_LATE` x2, `CYC_SWITCH`, `INST_NESTED` |
| `archive/rar` | rejected | rejected | `REP_TYPE_DEP` |
| `archive/respack` | generated | generated | - |
| `archive/rpm` | rejected | rejected | `OUT_NOTPASS` x3, `REP_NO_BOUND` x2, `SUBSCRIPT` x2, `INST_NESTED`, `INST_TYPE_DEP`, `OUT_IO` (at least) |
| `archive/xar` | generated | generated | - |
| `archive/zchunk` | rejected | rejected | `CAST`, `INST_NESTED` |
| `archive/zip` | rejected | rejected | `CYC_LATE`, `OUT_ORDER` |
| `archive/zisofs` | rejected | rejected | `INST_NOPOS`, `REP_NO_BOUND`, `ROOT` |
| `cad/monomakh_sapr_chg` | generated | generated | - |
| `common/bcd` | rejected | rejected | `SUBSCRIPT` x2, `REP_TYPE_DEP` |
| `common/bytes_with_io` | generated | generated | - |
| `common/dos_datetime` | generated | generated | - |
| `common/riff` | rejected | rejected | `IO_POS` x5, `IO_OTHER` x4, `INST_EXPR` x2, `INST_TYPE_DEP` x2, `CYC_LATE` |
| `common/utf16_with_bom` | rejected | rejected | `UTF16` |
| `common/utf8_string` | generated | generated | - |
| `common/vlq_base128_be` | rejected | rejected | `SUBSCRIPT` |
| `common/vlq_base128_le` | rejected | rejected | `BIG_LITERAL` x2, `SUBSCRIPT` |
| `database/dbf` | rejected | rejected | `INST_NESTED`, `OUT_NOTPASS` |
| `database/gettext_mo` | rejected | rejected | `OUT_NOTPASS` x10, `ROOT` x4 |
| `database/sqlite3` | rejected | rejected | `INST_NESTED`, `SUBSCRIPT` (at least) |
| `database/tsm` | rejected | rejected | `IO_POS`, `ROOT` |
| `executable/android_nanoapp_header` | generated | generated | - |
| `executable/dex` | rejected | rejected | `SUBSCRIPT` x13, `OUT_NOTPASS` x11, `BIG_LITERAL` x9, `CYC_SWITCH`, `ROOT` |
| `executable/dos_mz` | rejected | rejected | `IO_WINDOW` |
| `executable/elf` | rejected | rejected | `OUT_NOTPASS` x30, `ROOT` x2 (at least) |
| `executable/java_class` | rejected | rejected | `OUT_NOTPASS` x21, `CYC_SWITCH`, `SUBSCRIPT` |
| `executable/mach_o` | rejected | rejected | `ROOT` x11, `CYC_LATE` x7, `CYC_SWITCH` x2, `INST_TYPE_DEP` x2, `INST_REP_FIXED` (at least) |
| `executable/mach_o_fat` | rejected | rejected | `ROOT` x11, `CYC_LATE` x7, `CYC_SWITCH` x2, `INST_TYPE_DEP` x2, `INST_REP_FIXED` (at least) (only in an import) |
| `executable/microsoft_pe` | rejected | rejected | `OUT_NOTPASS` x11, `ROOT` (at least) |
| `executable/python_pyc_27` | rejected | rejected | `CYC_LATE` x8, `CYC_SWITCH` |
| `executable/swf` | generated | generated | - |
| `executable/uefi_te` | generated | generated | - |
| `filesystem/amlogic_emmc_partitions` | generated | generated | - |
| `filesystem/android_super` | rejected | rejected | `INST_TYPE_DEP` |
| `filesystem/apm_partition_table` | rejected | rejected | `ROOT` x3, `INST_EXPR` |
| `filesystem/apple_single_double` | rejected | rejected | `INST_TYPE_DEP` |
| `filesystem/btrfs_stream` | rejected | rejected | `SWITCH_MIXED` |
| `filesystem/cramfs` | rejected | rejected | `ROOT` x3, `CYC_LATE`, `CYC_REPEAT_LATE` |
| `filesystem/ext2` | rejected | rejected | `OUT_NOTPASS` x6, `INST_EXPR`, `IO_OTHER` |
| `filesystem/gpt_partition_table` | rejected | rejected | `ROOT` |
| `filesystem/iso9660` | rejected | rejected | `ROOT` x2, `CYC_LATE`, `CYC_REPEAT_LATE` |
| `filesystem/luks` | generated | generated | - |
| `filesystem/lvm2` | generated | generated | - |
| `filesystem/mbr_partition_table` | generated | generated | - |
| `filesystem/tplink_minifs` | rejected | rejected | `OUT_IO` x4, `SUBSCRIPT` x3, `INST_EXPR` (at least) |
| `filesystem/tr_dos_image` | rejected | rejected | `INST_NESTED` x2 |
| `filesystem/ubifs` | rejected | rejected | `INST_EXPR` x6, `OUT_NOTPASS` x3, `CYC_LATE`, `CYC_REPEAT_LATE`, `OUT_IO`, `ROOT` |
| `filesystem/vdi` | rejected | rejected | `OUT_NOTPASS` |
| `filesystem/vfat` | generated | generated | - |
| `filesystem/vmware_vmdk` | generated | generated | - |
| `filesystem/zx_spectrum_tap` | generated | generated | - |
| `firmware/andes_firmware` | generated | generated | - |
| `firmware/broadcom_trx` | rejected | rejected | `OUT_NOTPASS`, `ROOT` (at least) |
| `firmware/ines` | generated | generated | - |
| `firmware/uf2` | rejected | rejected | `INST_NESTED` |
| `firmware/uimage` | generated | generated | - |
| `font/grub2_font` | rejected | rejected | `ROOT` |
| `font/pcf_font` | rejected | rejected | `OUT_IO` x3, `INST_TYPE_DEP` |
| `font/ttf` | rejected | rejected | `OUT_IO` x3, `INST_TYPE_DEP`, `ROOT` |
| `game/allegro_dat` | rejected | rejected | `INST_NESTED` |
| `game/doom_wad` | rejected | rejected | `INST_REP_FIXED`, `INST_TYPE_DEP`, `ROOT` |
| `game/dune_2_pak` | rejected | rejected | `ROOT` x2, `OUT_NOTPASS` |
| `game/fallout2_dat` | rejected | rejected | `INST_EXPR` x2, `ROOT` x2, `INST_PROCESS` |
| `game/fallout_dat` | rejected | rejected | `ROOT` |
| `game/ftl_dat` | generated | generated | - |
| `game/gran_turismo_vol` | rejected | rejected | `OUT_NOTPASS` x2 |
| `game/heaps_pak` | rejected | rejected | `CYC_SWITCH`, `ROOT` |
| `game/heroes_of_might_and_magic_agg` | generated | generated | - |
| `game/heroes_of_might_and_magic_bmp` | generated | generated | - |
| `game/minecraft_nbt` | rejected | rejected | `CYC_SELF`, `CYC_SWITCH`, `REP_TYPE_DEP` |
| `game/quake2_md2` | rejected | rejected | `OUT_NOTPASS` x4, `ARRAY_VALUE` x2, `FLOAT_DIV` x2 |
| `game/quake_mdl` | generated | generated | - |
| `game/quake_pak` | rejected | rejected | `ROOT` |
| `game/renderware_binary_stream` | rejected | rejected | `CYC_LATE`, `CYC_REPEAT_LATE`, `CYC_SWITCH` |
| `game/saints_row_2_vpp_pc` | rejected | rejected | `OUT_IO` x2, `ROOT` |
| `game/warcraft_2_pud` | generated | generated | - |
| `geospatial/shapefile_index` | generated | generated | - |
| `geospatial/shapefile_main` | generated | generated | - |
| `hardware/dtb` | rejected | rejected | `OUT_IO` |
| `hardware/edid` | rejected | rejected | `FLOAT_DIV` x9, `INST_EXPR` x2 |
| `hardware/mifare/mifare_classic` | rejected | rejected | `OUT_NOTPASS` x6, `INST_EXPR` x5, `INST_REP_FIXED` x3, `REP_NO_BOUND` x2 |
| `image/bmp` | rejected | rejected | `FIELD_TYPE_DEP_EXPR` x2, `FLOAT_DIV` x2, `INST_TYPE_DEP`, `IO_POS`, `OUT_NOTPASS`, `ROOT` |
| `image/dicom` | rejected | rejected | `FIELD_TYPE_DEP_EXPR` x4 |
| `image/exif` | rejected | rejected | `FLOAT_DIV` x2, `ROOT` x2, `CYC_LATE`, `CYC_REPEAT_LATE`, `INST_TYPE_DEP` (at least) |
| `image/gif` | generated (not clean) | generated (not clean) | - |
| `image/gimp_brush` | rejected | rejected | `REP_TYPE_DEP` |
| `image/icc_4` | rejected | rejected | `INST_TYPE_DEP` |
| `image/ico` | rejected | rejected | `INST_EXPR` |
| `image/jpeg` | rejected | rejected | `FLOAT_DIV` x2, `ROOT` x2, `CYC_LATE`, `CYC_REPEAT_LATE`, `INST_TYPE_DEP` (at least) (only in an import) |
| `image/nitf` | rejected | rejected | `OUT_NOTPASS` x10, `REP_NO_BOUND` x5 |
| `image/pcx` | generated | generated | - |
| `image/pcx_dcx` | generated | generated | - |
| `image/pif` | rejected | rejected | `OUT_NOTPASS`, `REP_TYPE_DEP` |
| `image/png` | rejected | rejected | `FLOAT_DIV` x7, `INST_TYPE_DEP` x2, `PROCESS_COND` x2, `ROOT` x2, `TO_S` x2, `CYC_LATE`, `CYC_REPEAT_LATE`, `INST_NESTED` (at least) |
| `image/psx_tim` | generated | generated | - |
| `image/tga` | rejected | rejected | `INST_EXPR` |
| `image/webp` | generated (not clean) | rejected (`contents` with a condition) | `CONTENTS_IF` (only with the option) |
| `image/wmf` | generated (not clean) | generated (not clean) | - |
| `image/xwd` | generated | generated | - |
| `log/aix_utmp` | generated | generated | - |
| `log/glibc_utmp` | generated | generated | - |
| `log/hashcat_restore` | generated | generated | - |
| `log/mcap` | rejected | rejected | `ROOT` x7, `CYC_SWITCH` x2, `IO_POS` x2 |
| `log/sudoers_ts` | generated | generated | - |
| `log/systemd_journal` | rejected | rejected | `ROOT` x4, `CYC_LATE` |
| `log/windows_evt_log` | generated | generated | - |
| `machine_code/code_6502` | generated | generated | - |
| `macos/compressed_resource` | rejected | rejected | `INST_TYPE_DEP` |
| `macos/ds_store` | rejected | rejected | `OUT_NOTPASS` x4, `ROOT` x3, `CYC_LATE`, `INST_NOPOS`, `REP_NO_BOUND`, `SWITCH_MIXED` |
| `macos/mac_os_resource_snd` | rejected | rejected | `OUT_NOTPASS` x4, `ARRAY_VALUE`, `FLOAT_DIV`, `IO_POS` |
| `macos/resource_compression/dcmp_0` | rejected | rejected | `FIELD_TYPE_DEP_EXPR` x3, `ARRAY_VALUE` (at least) |
| `macos/resource_compression/dcmp_1` | rejected | rejected | `ARRAY_VALUE`, `FIELD_TYPE_DEP_EXPR` (at least) |
| `macos/resource_compression/dcmp_2` | rejected | rejected | `INDEX_OUT`, `SWITCH_MIXED` (at least) |
| `macos/resource_compression/dcmp_variable_length_integer` | rejected | rejected | `FIELD_TYPE_DEP_EXPR` |
| `macos/resource_fork` | rejected | rejected | `INST_EXPR` x2, `OUT_IO` x2, `OUT_NOTPASS` |
| `media/android_opengl_shaders_cache` | generated | generated | - |
| `media/au` | generated | generated | - |
| `media/avi` | rejected | rejected | `CYC_SWITCH` |
| `media/blender_blend` | rejected | rejected | `OUT_NOTPASS` x7, `ARRAY_VALUE` |
| `media/creative_voice_file` | rejected | rejected | `FLOAT_DIV` x4 |
| `media/genmidi_op2` | generated | generated | - |
| `media/id3v1_1` | generated | generated | - |
| `media/id3v2_3` | rejected | rejected | `INST_NESTED` |
| `media/id3v2_4` | rejected | rejected | `INST_NESTED`, `OUT_ORDER` (at least) |
| `media/magicavoxel_vox` | generated | generated | - |
| `media/ogg` | generated | generated | - |
| `media/quicktime_mov` | rejected | rejected | `CYC_SWITCH` |
| `media/standard_midi_file` | rejected | rejected | `SUBSCRIPT` (only in an import) |
| `media/stl` | generated | generated | - |
| `media/tracker_modules/fasttracker_xm_module` | rejected | rejected | `FIELD_TYPE_DEP_EXPR`, `INDEX_OUT`, `SUBSCRIPT` |
| `media/tracker_modules/s3m` | generated | generated | - |
| `media/vp8_duck_ivf` | generated | generated | - |
| `media/wav` | rejected | rejected | `IO_OTHER` x9, `IO_POS` x5, `INST_TYPE_DEP` x4, `INST_EXPR` x3, `CYC_LATE` |
| `ml/gguf` | rejected | rejected | `ARRAY_VALUE` x7, `CAST_USER` x2, `SUBSCRIPT` x2, `CYC_SWITCH`, `INST_EXPR`, `IO_POS` (at least) |
| `network/bitcoin_transaction` | generated | generated | - |
| `network/dime_message` | generated | generated | - |
| `network/dns_packet` | rejected | rejected | `CYC_LATE`, `CYC_REPEAT_LATE`, `ROOT` |
| `network/ethernet_frame` | rejected | rejected | `CYC_LATE`, `CYC_SWITCH` (only in an import) |
| `network/hccap` | generated | generated | - |
| `network/hccapx` | generated | generated | - |
| `network/icmp_packet` | generated | generated | - |
| `network/ipv4_packet` | rejected | rejected | `CYC_LATE`, `CYC_SWITCH` (only in an import) |
| `network/ipv6_packet` | rejected | rejected | `CYC_LATE`, `CYC_SWITCH` (only in an import) |
| `network/microsoft_network_monitor_v2` | rejected | rejected | `CYC_LATE`, `CYC_SWITCH`, `ROOT` |
| `network/packet_ppi` | rejected | rejected | `CYC_LATE`, `CYC_SELF`, `CYC_SWITCH` |
| `network/pcap` | rejected | rejected | `CYC_LATE`, `CYC_SELF`, `CYC_SWITCH` (only in an import) |
| `network/protocol_body` | rejected | rejected | `CYC_LATE`, `CYC_SWITCH` |
| `network/rtcp_payload` | rejected | rejected | `INST_NOPOS` x2 |
| `network/rtp_packet` | rejected | rejected | `INST_EXPR` x3 |
| `network/rtpdump` | rejected | rejected | `INST_EXPR` x3 (only in an import) |
| `network/some_ip/some_ip` | rejected | rejected | `INST_NESTED` x2, `BITFIELD_IMPORT` |
| `network/some_ip/some_ip_container` | rejected | rejected | `INST_NESTED` x2, `BITFIELD_IMPORT` (only in an import) |
| `network/some_ip/some_ip_sd` | generated | generated | - |
| `network/some_ip/some_ip_sd_entries` | generated | generated | - |
| `network/some_ip/some_ip_sd_options` | generated | generated | - |
| `network/tcp_segment` | generated | generated | - |
| `network/tls_client_hello` | generated | generated | - |
| `network/udp_datagram` | generated | generated | - |
| `network/websocket` | generated | generated | - |
| `scientific/nt_mdt/nt_mdt` | rejected | rejected | `OUT_NOTPASS` x3, `SUBSCRIPT` x2, `REP_NO_BOUND` |
| `scientific/nt_mdt/nt_mdt_pal` | rejected | rejected | `OUT_NOTPASS` x2 |
| `scientific/spectroscopy/avantes_roh60` | generated | generated | - |
| `scientific/spectroscopy/specpr` | rejected | rejected | `FLOAT_DIV` |
| `security/efivar_signature_list` | generated | generated | - |
| `security/openpgp_message` | rejected | rejected | `CYC_SWITCH`, `FIELD_TYPE_DEP_EXPR` |
| `security/ssh_public_key` | generated | generated | - |
| `serialization/asn1/asn1_der` | rejected | rejected | `CYC_SWITCH` |
| `serialization/bson` | rejected | rejected | `CYC_LATE`, `CYC_SWITCH` |
| `serialization/chrome_pak` | rejected | rejected | `OUT_NOTPASS` x2 |
| `serialization/google_protobuf` | rejected | rejected | `SUBSCRIPT` x7, `BIG_LITERAL`, `SWITCH_MIXED` |
| `serialization/microsoft_cfb` | rejected | rejected | `ROOT` x4 |
| `serialization/msgpack` | rejected | rejected | `CYC_LATE` x2, `SWITCH_SIGNS` |
| `serialization/php_serialized_value` | rejected | rejected | `CYC_LATE` x2, `CYC_SWITCH` |
| `serialization/python_pickle` | rejected | rejected | `SWITCH_MIXED` |
| `serialization/ruby_marshal` | rejected | rejected | `CYC_SWITCH`, `FIELD_TYPE_DEP_EXPR` |
| `windows/regf` | generated | generated | - |
| `windows/windows_lnk_file` | generated | generated | - |
| `windows/windows_minidump` | rejected | rejected | `ROOT` x2, `INST_TYPE_DEP` |
| `windows/windows_resource_file` | rejected | rejected | `IO_POS` x3 |
| `windows/windows_shell_items` | generated | generated | - |
| `windows/windows_systemtime` | generated | generated | - |

## Groups

The table is sorted by the number of formats that have the group. "Formats" is the number of the 119 rejected formats in
whose description the group was found (in any place, in an import too); "alone" the number of those that have this group
only; "first" the number of formats whose first message of the compiler is of this group (the figures of `SURVEY.md`
come from the first message). "Suite" gives the formats of the 32 rejected formats of the suite that have the same
construct, "-" a group that the suite does not have. `CONTENTS_IF` (`contents` with a condition) is rejected only with
`--read-write` (2 formats: `archive/cpio_old_le`, `image/webp`) and is not among the 33 groups of the reasons for the
119.

| Group | Construct | Formats | Alone | First | Suite |
|---|---|---|---|---|---|
| `ROOT` | `io: _root._io` (or `_root._io.size`) in a type that is not the top-level type | 37 | 8 | 24 | nav_parent2, nav_parent3 |
| `OUT_NOTPASS` | a value of `_parent` or `_root` that is an array, a float or a user type, or a member that is not found | 27 | 5 | 21 | index_to_param_eos, index_to_param_expr, index_to_param_until, instance_io_user_earlier |
| `CYC_LATE` | a cycle of types that no field can break | 27 | 0 | 6 | - |
| `CYC_SWITCH` | a `switch-on` field inside a cycle of types | 25 | 3 | 25 | - |
| `INST_TYPE_DEP` | a parse instance whose type is chosen by `switch-on` | 17 | 4 | 4 | io_local_var |
| `INST_EXPR` | a parse instance used in an expression that cannot keep it | 15 | 4 | 4 | - |
| `INST_NESTED` | a parse instance, or a repeated field, of a nested value that an expression reads | 13 | 4 | 7 | expr_2 |
| `SUBSCRIPT` | a subscript of a repeated member with an index that is not a constant | 13 | 2 | 5 | imports_abs, params_pass_array_usertype |
| `FLOAT_DIV` | division of floating-point numbers | 9 | 2 | 3 | - |
| `OUT_IO` | `_io` of a value from outside other than `.size`, or an `io` of a field of `_parent` | 8 | 1 | 4 | process_repeat_usertype_dynarg_* |
| `IO_POS` | `_io.pos` or `_io.eof` in an expression of a parse instance or of a type read in the stream of its parent | 8 | 1 | 1 | instance_in_sized |
| `CYC_REPEAT_LATE` | a repetition that is parsed late, in a cycle of types, whose element type needs values from `_parent` or `_root` | 8 | 0 | 0 | - |
| `FIELD_TYPE_DEP_EXPR` | a field whose type is chosen by `switch-on`, read in an expression | 8 | 2 | 4 | switch_integers2 |
| `SWITCH_MIXED` | a `switch-on` whose cases mix an integer type with other types | 6 | 2 | 4 | - |
| `REP_NO_BOUND` | a repetition whose count comes from the data, whose elements may read nothing and depend on `_index` | 6 | 0 | 0 | - |
| `ARRAY_VALUE` | a value instance that is an array, or an array literal that is not bytes | 6 | 0 | 0 | expr_calc_array_ops, params_pass_array_*, type_ternary_2nd_falsy |
| `REP_TYPE_DEP` | a repetition of a field whose type is chosen by `switch-on` | 5 | 2 | 3 | - |
| `INST_REP_FIXED` | a parse instance with `repeat` of fixed-size numbers | 4 | 0 | 0 | - |
| `INST_NOPOS` | a parse instance without `pos` | 3 | 1 | 1 | - |
| `IO_OTHER` | an `io:` that is not `_root._io`, `X._io` or `_root.X._io` | 3 | 0 | 0 | - |
| `BIG_LITERAL` | an integer literal above the largest signed 64-bit integer | 3 | 0 | 0 | - |
| `CYC_SELF` | a field whose type depends on a value and can be the type itself | 3 | 0 | 0 | recursive_one |
| `OUT_ORDER` | a value of `_parent` or `_root` that is parsed after the field that needs it | 2 | 0 | 0 | debug_array_user_current_excluded |
| `INDEX_OUT` | `_index` outside of the element of a repetition | 2 | 0 | 0 | - |
| `BITFIELD_IMPORT` | a type of another description that starts with a bit field, used where the stream may be inside a byte | 2 | 0 | 0 | - |
| `CAST` | a cast of an integer that can lie outside the type | 1 | 0 | 1 | - |
| `UTF16` | a conditional expression between UTF-16 strings of two byte orders | 1 | 1 | 1 | - |
| `IO_WINDOW` | the window of a field is not kept | 1 | 1 | 1 | - |
| `INST_PROCESS` | a parse instance with `process` | 1 | 0 | 0 | - |
| `PROCESS_COND` | `process`, or a field with `process`, in a conditional expression | 1 | 0 | 0 | type_ternary |
| `TO_S` | `.to_s` of bytes with an encoding that the description builds | 1 | 0 | 0 | str_encodings_escaping_to_s |
| `CAST_USER` | a cast of a value of one user type to another | 1 | 0 | 0 | - |
| `SWITCH_SIGNS` | a `switch-on` that mixes signed and unsigned integers | 1 | 0 | 0 | - |
| `CONTENTS_IF` | `contents` with a condition (`Write` only) | 0 (2 with `--read-write`) | - | - | - |

Reasons of the suite that the 119 formats do not have: `nav_root_recursive` (`_root` in a description whose top-level
type contains itself), `nav_parent_recursive`, `nav_parent_false`, `expr_str_encodings`, `str_encodings_escaping_enc`,
`expr_io_ternary` and `process_coerce_switch`. The gallery does not need them; what it needs and the suite does not have
is most of the table: the cycles, the repetitions without a bound, the parse instances of the several kinds, the integer
literal above `S64`, the mixed `switch-on`, the division of floats.

What the groups are, in the words of the backend where it matters:

- `ROOT`, `OUT_NOTPASS`, `OUT_ORDER`, `OUT_IO`: the types of the generated code do not know their parent or the root;
  what a type needs from them is a parameter of its `Parse` that the caller computes (`docs/codegen.md`, "References to
  the parent and the root"). Only an integer, a boolean or an enumeration can be passed, and it must be known when the
  call is made. `ROOT` is the largest group by far: of its 86 places 84 are an `io: _root._io` on an instance of a type
  that is not the top-level type, that is a parse instance that reads from the whole file at a position (`body` of an
  entry in `android_dto`, `fallout_dat`, `quake_pak`, `gpt_partition_table`, ...). The same instance in the top-level
  type is generated.
- `CYC_*`: types that contain each other (a tree, a chunk that holds chunks) and need the cycle broken in a way that the
  generated code can do (`docs/codegen.md`, "Types that contain each other"); `CYC_SWITCH` (a field of the cycle whose
  type depends on a value, `dex`, `java_class`, `minecraft_nbt`), `CYC_LATE` (no field can be left out of the record),
  `CYC_SELF` and `CYC_REPEAT_LATE`.
- `INST_*`: parse instances (`instances:` with `pos`) that the generated code cannot keep: of a type chosen by `switch-
  on`, of a nested value, read by an expression, without `pos`, with `repeat`, with `process`.
- `SUBSCRIPT`, `ARRAY_VALUE`, `REP_*`, `INDEX_OUT`: the elements of a repetition are parsed one by one and not kept, so
  a subscript with an index that is not a constant, an array as a value and a use of `_index` outside the element have
  nothing to read.
- `BIG_LITERAL` is new with the gallery: `common/vlq_base128_le` and `_be` (and what imports them) compare with
  `0x8000_0000_0000_0000`, which is above `S64`; the generated code knows it as a `U64` that only a comparison can use.

## What to do first

The greedy cover, with what each step frees (the formats whose groups are then all removed), the number of formats free
after it, and the formats. "Frees" counts only the formats that were not free before; a group that frees few formats
alone may be needed by many that wait for a second group.

| Step | Group | Frees | Total | Formats freed |
|---|---|---|---|---|
| 1 | `ROOT` | 8 | 8 | `archive/android_bootldr_huawei`, `archive/android_dto`, `archive/mozilla_mar`, `filesystem/gpt_partition_table`, `font/grub2_font`, `game/fallout_dat`, `game/quake_pak`, `serialization/microsoft_cfb` |
| 2 | `OUT_NOTPASS` | 10 | 18 | `archive/android_bootldr_qcom`, `database/gettext_mo`, `executable/elf`, `executable/microsoft_pe`, `filesystem/vdi`, `firmware/broadcom_trx`, `game/dune_2_pak`, `game/gran_turismo_vol`, `scientific/nt_mdt/nt_mdt_pal`, `serialization/chrome_pak` |
| 3 | `INST_TYPE_DEP` | 5 | 23 | `filesystem/android_super`, `filesystem/apple_single_double`, `image/icc_4`, `macos/compressed_resource`, `windows/windows_minidump` |
| 4 | `INST_EXPR` | 5 | 28 | `filesystem/apm_partition_table`, `image/ico`, `image/tga`, `network/rtp_packet`, `network/rtpdump` |
| 5 | `INST_NESTED` | 5 | 33 | `database/dbf`, `filesystem/tr_dos_image`, `firmware/uf2`, `game/allegro_dat`, `media/id3v2_3` |
| 6 | `OUT_IO` | 5 | 38 | `font/pcf_font`, `font/ttf`, `game/saints_row_2_vpp_pc`, `hardware/dtb`, `macos/resource_fork` |
| 7 | `CYC_SWITCH` | 4 | 42 | `game/heaps_pak`, `media/avi`, `media/quicktime_mov`, `serialization/asn1/asn1_der` |
| 8 | `CYC_LATE` | 10 | 52 | `archive/phar_without_stub`, `executable/python_pyc_27`, `log/systemd_journal`, `network/ethernet_frame`, `network/ipv4_packet`, `network/ipv6_packet`, `network/microsoft_network_monitor_v2`, `network/protocol_body`, `serialization/bson`, `serialization/php_serialized_value` |
| 9 | `SUBSCRIPT` | 5 | 57 | `common/vlq_base128_be`, `database/sqlite3`, `executable/java_class`, `filesystem/tplink_minifs`, `media/standard_midi_file` |
| 10 | `CYC_REPEAT_LATE` | 5 | 62 | `filesystem/cramfs`, `filesystem/iso9660`, `filesystem/ubifs`, `game/renderware_binary_stream`, `network/dns_packet` |
| 11 | `FLOAT_DIV` | 5 | 67 | `hardware/edid`, `image/exif`, `image/jpeg`, `media/creative_voice_file`, `scientific/spectroscopy/specpr` |
| 12 | `FIELD_TYPE_DEP_EXPR` | 4 | 71 | `image/dicom`, `macos/resource_compression/dcmp_variable_length_integer`, `security/openpgp_message`, `serialization/ruby_marshal` |
| 13 | `IO_POS` | 4 | 75 | `database/tsm`, `image/bmp`, `log/mcap`, `windows/windows_resource_file` |
| 14 | `ARRAY_VALUE` | 5 | 80 | `game/quake2_md2`, `macos/mac_os_resource_snd`, `macos/resource_compression/dcmp_0`, `macos/resource_compression/dcmp_1`, `media/blender_blend` |
| 15 | `REP_TYPE_DEP` | 4 | 84 | `archive/rar`, `common/bcd`, `image/gimp_brush`, `image/pif` |
| 16 | `SWITCH_MIXED` | 3 | 87 | `archive/android_sparse`, `filesystem/btrfs_stream`, `serialization/python_pickle` |
| 17 | `REP_NO_BOUND` | 3 | 90 | `archive/rpm`, `image/nitf`, `scientific/nt_mdt/nt_mdt` |
| 18 | `INST_REP_FIXED` | 4 | 94 | `executable/mach_o`, `executable/mach_o_fat`, `game/doom_wad`, `hardware/mifare/mifare_classic` |
| 19 | `IO_OTHER` | 3 | 97 | `common/riff`, `filesystem/ext2`, `media/wav` |
| 20 | `INST_NOPOS` | 3 | 100 | `archive/zisofs`, `macos/ds_store`, `network/rtcp_payload` |
| 21 | `CYC_SELF` | 3 | 103 | `game/minecraft_nbt`, `network/packet_ppi`, `network/pcap` |
| 22 | `BIG_LITERAL` | 3 | 106 | `common/vlq_base128_le`, `executable/dex`, `serialization/google_protobuf` |
| 23 | `OUT_ORDER` | 2 | 108 | `archive/zip`, `media/id3v2_4` |
| 24 | `INDEX_OUT` | 2 | 110 | `macos/resource_compression/dcmp_2`, `media/tracker_modules/fasttracker_xm_module` |
| 25 | `BITFIELD_IMPORT` | 2 | 112 | `network/some_ip/some_ip`, `network/some_ip/some_ip_container` |
| 26 | `UTF16` | 1 | 113 | `common/utf16_with_bom` |
| 27 | `SWITCH_SIGNS` | 1 | 114 | `serialization/msgpack` |
| 28 | `IO_WINDOW` | 1 | 115 | `executable/dos_mz` |
| 29 | `INST_PROCESS` | 1 | 116 | `game/fallout2_dat` |
| 30 | `CAST_USER` | 1 | 117 | `ml/gguf` |
| 31 | `CAST` | 1 | 118 | `archive/zchunk` |
| 32 | `TO_S` | 0 | 118 | none (needed with a later group) |
| 33 | `PROCESS_COND` | 1 | 119 | `image/png` |

Reading the table: the first two steps, `ROOT` and `OUT_NOTPASS`, both of the group of `_parent` and `_root` as values,
free 18 formats and are the only ones with a double-digit gain at the start. The next four (three kinds of parse
instance and `_io` of a value from outside) free 20. The two cycle groups (`CYC_SWITCH`, `CYC_LATE`) free 14 together
and are the largest design work. From step 9 on every step frees five or fewer formats; the end of the table is a long
tail of constructs that free one to three formats each.

The order is the greedy one; a maintainer who weighs effort should read it with the next section. `ROOT` is also the
cheapest of the first group of steps, so the greedy order and the order by effort agree at the start. The cycle groups
free many formats late (`CYC_LATE` has 27 formats, none of which it frees alone, and gets 10 at step 8), because those
formats need the groups before it as well.

## Effort and fit

All entries of this table are estimates from reading the generator and `docs/codegen.md`; none was tried. Fit: `Z` the
construct fits the zero-copy model (a change of the generator), `H` it needs the planned variant with heap storage, `L`
it is a limit of the design as it is described in `docs/codegen.md` (to lift it the design would have to change). Two
letters mean that a part of the group fits and another part does not.

| Group | Formats | Alone | Fit | Effort | Why |
|---|---|---|---|---|---|
| `ROOT` | 37 | 8 | Z | small to medium | The root stream is the whole buffer; `_root.x` of integers is passed as a parameter already, and `scanRefs` stops at `_root` used as a value (AdaClassCompiler.scala, `case Some((ORoot, true))`). `docs/codegen.md` says `_root._io.size` is accepted; in a nested type it is not (repro/root1/d.ksy) |
| `OUT_NOTPASS` | 27 | 5 | Z/H | medium | a user type can be a parameter that is kept as a whole (a copy of the record), a float is a scalar; an array is not kept by the zero-copy parse and needs the heap variant |
| `CYC_LATE` | 27 | 0 | H | large | no repetition, `if` field or instance is left to be parsed late (rules 1 to 5 of the cycle breaking), or an expression reads the candidates |
| `CYC_SWITCH` | 25 | 3 | H | large | a variant record cannot be a component of a type that contains itself without a pointer; the cycle breaking of `docs/codegen.md` ("Types that contain each other") leaves out only repetitions, fields with `if` and instances |
| `INST_TYPE_DEP` | 17 | 4 | Z | medium | the accessor of an instance would have to return a variant record |
| `INST_EXPR` | 15 | 4 | Z/H | medium | only an instance that an expression of the `seq` needs is kept |
| `INST_NESTED` | 13 | 4 | Z/H | medium | an instance of a nested value needs the buffer and the stream of the parent |
| `SUBSCRIPT` | 13 | 2 | H | large | the elements are parsed one by one and not kept; finding one would parse those before it again at every use |
| `FLOAT_DIV` | 9 | 2 | Z | small to medium | the float proof steps (`docs/codegen.md`, "Float steps of a procedure") need a rule for the division by zero and for the range |
| `OUT_IO` | 8 | 1 | L/Z | medium | the stream of the parent is at another position when the child is read (`docs/codegen.md`); a window kept in the type that has the field could be passed |
| `IO_POS` | 8 | 1 | L | small | the other targets answer with the position of the first use; a copy of the stream at the end of `Parse` cannot (`docs/codegen.md`, "`_io` in a value instance") |
| `CYC_REPEAT_LATE` | 8 | 0 | H | medium | the repetition is the use that the cycle breaking leaves out, and its elements are then parsed with the cursor, where the arguments for `_parent` or `_root` are not at hand |
| `FIELD_TYPE_DEP_EXPR` | 8 | 2 | Z | medium | the accessor of a variant is a function with a precondition; the translator has to know the case |
| `SWITCH_MIXED` | 6 | 2 | Z | small to medium | the integer cases share one component and the others are variants |
| `REP_NO_BOUND` | 6 | 0 | Z | small to medium | the loop needs a bound that the proof can see |
| `ARRAY_VALUE` | 6 | 0 | H | large | needs kept arrays |
| `REP_TYPE_DEP` | 5 | 2 | H | medium | elements of a variant type are not kept |
| `INST_REP_FIXED` | 4 | 0 | Z | small | a case of the accessor that reads the numbers; the elements are not needed by `seq` |
| `INST_NOPOS` | 3 | 1 | Z | small | the instance starts where the stream is; the other targets parse it at first use |
| `IO_OTHER` | 3 | 0 | Z | medium | the stream of an instance, or a stream that an expression chooses |
| `BIG_LITERAL` | 3 | 0 | Z | small | the literal is a U64 that exists only as an operand of a comparison (`AdaTranslator.scala`) |
| `CYC_SELF` | 3 | 0 | H | medium | same as the previous group, directly recursive |
| `OUT_ORDER` | 2 | 0 | L | not worth it | the parent passes the value at the call; the later field does not exist yet. Another design (the child asked later) would be needed |
| `INDEX_OUT` | 2 | 0 | Z | small | a single case |
| `BITFIELD_IMPORT` | 2 | 0 | Z | small | the check that the stream is at a byte boundary is a precondition that the importer cannot know |
| `CAST` | 1 | 0 | Z | small | a single case |
| `UTF16` | 1 | 1 | Z | small | a single case |
| `IO_WINDOW` | 1 | 1 | Z | small | a single case |
| `INST_PROCESS` | 1 | 0 | Z | small | a single case |
| `PROCESS_COND` | 1 | 0 | Z | small to medium | the size of the processed value exists only when it is asked for |
| `TO_S` | 1 | 0 | Z | small | a single case |
| `CAST_USER` | 1 | 0 | H | medium | a single case (gguf) |
| `SWITCH_SIGNS` | 1 | 0 | Z | small | a single case |

What the table says in short (estimates): the groups that fit the zero-copy model free 54 formats alone or in
combination with each other; the cycle groups, `SUBSCRIPT`, `ARRAY_VALUE` and `REP_TYPE_DEP` wait for the heap variant;
`OUT_ORDER` and a part of `IO_POS` and `OUT_IO` are limits of the design.

A check of one claim of the table, made for this document: `ROOT` is what `nav_parent2` and `nav_parent3` of the suite
have, and `docs/codegen.md` says that `_root._io.size` is accepted as a stream from outside. The reduced descriptions
below (all in the scratch directory of the run, `repro/root1` and `repro/root2`) give, with the backend of `main`:

| Description | Result |
|---|---|
| a nested type with an instance `io: _root._io`, `pos: ofs`, `size: len` | rejected: `_root` used as a value |
| the same instance with `type: u1` instead of `size` | rejected: `_root` used as a value |
| the same instance in the top-level type | generated |
| a nested type with `value: _root._io.size - ofs` | rejected: `_root` used as a value |
| a nested type with `size: _root._io.size - ofs` in its `seq` | rejected: `_root` used as a value |
| a nested type with `value: _root.n + ofs` (`n` a `u1` of the top-level type) | generated |

So `_root._io.size` of a nested type is rejected although the documentation lists it; either the text or the check is
wrong, and the gallery needs the stream as a whole (`io:`), which the documentation says is rejected. This is recorded,
not changed.

## The three formats that are not clean

`gif`, `webp` and `wmf` are generated and compile without a message, and the proof run of their parsers is not clean.
They were run again here: `scripts/survey.sh --prove --jobs 1 --formats DIR` with the three descriptions in DIR, plain
and with `--read-write`, the compiler of `main`, `KSF_DIR` for the imports, `--level=1 --timeout=5` and the proof cache.
Plain: 3 generated, 3 of 3 compile without a message, 0 of 3 are proved without a message. With the option: 2 generated
(`webp` is rejected), 2 compile, 0 of 2 are proved without a message. The messages are those of `SURVEY.md`, line
numbers included (the runs are in `unclean/out` and `unclean/out_rw` of the scratch directory). `executable/uefi_te`,
the fourth format that `SURVEY.md` lists, is described there as fixed after its run and was not run again here.

| Format | Plain | With `--read-write` |
|---|---|---|
| `image/gif` | `gif.adb:287:89: medium: precondition might fail, cannot prove Left <= S64'Last / Right [provers reached time limit before completing the proof]` (in inlined expression function body at `kaitai-arithmetic.ads:154`); `gif.adb:403:22: medium: assertion might fail, cannot prove Same_Window (Before, After) [provers reached time and memory limit before completing the proof]` (in inlined expression function body at `kaitai-streams.ads:108`) | the same two kinds: the precondition at `gif.adb:591:89` and `635:89`, the assertion at `gif.adb:861:22`; and `gif.ads:2720:17: medium: postcondition might fail, cannot prove Kaitai.Writers.Is_Valid (W, Target) [provers reached time and memory limit before completing the proof]` |
| `image/webp` | `webp.adb:251:15: warning: unused assignment` | rejected (`contents` with a condition) |
| `image/wmf` | `wmf.adb:205:15: warning: unused assignment` | `wmf.adb:697:15: warning: unused assignment` |

For each: the construct that causes it, the smallest description found that shows it (the files are in `unclean/` of the
scratch directory; each was generated and proved with the same switches), whether it would make a case for
`compiler/diff-formats`, and what a fix would have to do. Nothing is fixed here.

### `image/gif`: the multiplication (`gif.adb:287`)

Line 287 is the `Substream` of `local_color_table` in `Local_Image_Descriptor_Type.Parse`: the field has `size:
color_table_size * 3` and `color_table_size` is the value instance `2 << (flags & 7)`. The generated expression is
`Multiply (Bit_Shift_Left (2, Bit_And (Flags, 7)), 3)`. The message is the precondition of `Multiply` (`Multiply_OK`:
the overflow test of a product, which reads `Left <= S64'Last / Right`). The prover has to know that the left operand is at most 256. `Bit_And` has a postcondition that bounds
the result by 7, `Bit_Shift_Left` (`src/kaitai-arithmetic.ads:123`, an expression function over `Shift_Left (U64'Mod
(Value), Natural (Amount))`) has none, so the proof has to do the bit-vector reasoning itself and reaches the time
limit. A description of four fields shows it (`gif_mul.ksy`; `gif_mul.adb:12:76`, and with the option twice in
`gif_mul.ads`):

```yaml
meta:
  id: gif_mul
  endian: le
seq:
  - id: flags
    type: u1
  - id: table
    size: (2 << (flags & 7)) * 3
```

Fit for `compiler/diff-formats`: yes, as a description that the proof survey (`scripts/survey.sh --prove --formats
compiler/diff-formats`) would fail on until it is fixed; the comparison with Python has nothing to add (it parses the
same). Fix: a postcondition of `Bit_Shift_Left` for a small amount and a small value (the library), or an expression
that the generator can bound from the masks (`x & 7`, a shift of a constant by it) and emit as a constant range. Not
tried.

### `image/gif`: `Same_Window` (`gif.adb:403`) and the `Write` postcondition (`gif.ads:2720`)

Line 403 is `pragma Assert (Kaitai.Streams.Advanced (S_Entry, S))` after the loop of the field `blocks` (`repeat:
until`, `repeat-until: _io.eof or _.block_type == block_type::end_of_file`) in the top-level `Parse`; `Advanced`
(`src/kaitai-streams.ads:108`) is `Same_Window` and the position and the status. The provers reach the time and the
memory limit. This one is not a single construct. Reduction by hand, with each step generated and proved:

- the description without its `hdr` and with only `logical_screen_descriptor`, `global_color_table` and `blocks` still
  has the message; with only `blocks` (`gif_a`), or without `global_color_table` (`gif_no_global`, `gif_lsd_blocks`) it
  has not (only the multiplication remains)
- with the unused types `local_image_descriptor` and `image_data` removed, the message stays (`m1`, 168 lines; the file
  is `unclean/r9/f/m1.ksy`); with `block` limited to the case `extension` and the cases of `extension` limited to
  `comment` and `_` it is gone (`m2`, `m3`), and with `block` limited to the case `local_image_descriptor` it is gone
  (`h2`)
- hand-made descriptions of the same shape (a repeat-until over blocks with a `switch-on`, a nested repeat-until of
  sub-blocks, a table with `if` and `size` before the loop) prove without a message (`gif_win`, `gif_win2`, `nest1`,
  `nest2`, `win1`, `win2`)

So the assertion is a proof that needs the context of several nested `Parse` calls in one loop body and is at the edge
of the time limit; it was not isolated to a smaller description than `m1`. The `Write` postcondition `Is_Valid (W,
Target)` of `gif.ads:2720` (the top-level `Write`) shows only with the option, with the same limits (time and memory);
it was not reduced. Fit for `compiler/diff-formats`: `m1` is too large for that directory and the finding depends on the
time limit; it is better kept as the gallery format that it is. Fix: more help for the provers (an intermediate
assertion or a lemma about `Advanced` over the loop), or the loop body split into a procedure with a contract; which of
the two works was not tried.

### `image/webp`: unused assignment (`webp.adb:251`)

Line 251 is `This := (others => <>);`, the first statement of `Parse` of `Chunk_Type`. The smallest description found
that shows the warning (`unclean/r2/f/v_pad.ksy`, flagged at `v_pad.adb:41:15`) is a type with a sized field whose type
is chosen by `switch-on` and, after it, a field `contents` with a condition. Without the last field (`v_enum_only`), or
with the enumeration check `valid: in-enum: true` and no last field (`v_enum_valid`), there is no message. In the
gallery the last field is `padding` (`contents: [0x00]`, `if: len_data % 2 != 0`).

```yaml
meta:
  id: v_pad
  endian: le
seq:
  - id: chunks
    type: chunk
    repeat: eos
types:
  chunk:
    seq:
      - id: name
        type: u4
        enum: names
      - id: len_data
        type: u4
      - id: data
        size: len_data
        type:
          switch-on: name
          cases:
            names::a: ta
            names::b: tb
      - id: padding
        contents: [0x00]
        if: len_data % 2 != 0
  ta:
    seq:
      - id: x
        type: u1
  tb:
    seq:
      - id: y
        type: u2
enums:
  names:
    1: a
    2: b
```

### `image/wmf`: unused assignment (`wmf.adb:205`)

Line 205 (697 with the option) is the same statement in `Parse` of `Record_Type`. The smallest description found
(`unclean/r3/f/wmf_like.ksy`, flagged at `wmf_like.adb:39:15`) is a type with a field whose type is chosen by
`switch-on`, with a `size` that is an expression that can overflow (`(size - 3) * 2`, which the generated code guards
with `Multiply_OK` and, in the `else` branch, `Fail`); with `size: len_data` instead of the product there is no message
(`sw_sized`):

```yaml
meta:
  id: wmf_like
  endian: le
seq:
  - id: records
    type: record
    repeat: eos
types:
  record:
    seq:
      - id: size
        type: u4
      - id: function
        type: u2
      - id: params
        size: (size - 3) * 2
        type:
          switch-on: function
          cases:
            1: ta
            2: tb
  ta:
    seq:
      - id: x
        type: u1
  tb:
    seq:
      - id: y
        type: u2
```

Both warnings are of the same kind and on the same statement: a record that is assigned the aggregate of its default
values and then has every component assigned, so flow analysis reports the first assignment as never used. Why the
shapes without a conditional statement before the end of `Parse` do not give it (`sw_sized`, `v_enum_only`) was not
found out. The two minimal triggers (a guarded product in `size`, a `contents` with a condition) have in common that
`Parse` has an `if` that does not assign a component of `This`; that this is the cause is a guess. Fit for
`compiler/diff-formats`: yes, both are small and show in `scripts/survey.sh --prove --formats compiler/diff-formats`,
which counts a flow warning as "not proved"; each would make the survey of that directory fail until it is fixed, so it
is added with the fix. Fix: the generator emits the initial aggregate because `This` must be defined when the stream
fails; the fix is either to leave it out where every component is assigned in every path, which the generator would have
to know, or to state the intent (`pragma Warnings`, or an assignment that is used); which one the maintainer wants is a
decision, and the cause above is to be checked first.

## Comparison with the Python target

`scripts/diff-python.sh` compares the Ada parser of a format with the Python parser that the same compiler generates, on
the same input files, for every field, instance and element (and, with `--write`, `--set` and `--build`, the writers,
the setters and the builders). The gallery has no data files; the script needs an input for each format. For this run:

- **36 of the 73 generated formats have an input.** 32 are synthetic: a generator written for this run (`mkdata.py` in
  the scratch directory) makes for each a small file that follows the structure of the description (the magic numbers, a
  table, a record or two). 4 are files of the public repository `kaitai-io/kaitai_struct_samples` (commit 11ccc86d, MIT
  licence; the `.license` files of that repository name the authors of the samples): `xar`
  (`apple-sha512-files-gzip.xar`), `android_nanoapp_header` (`imu_cal.napp_header`), `amlogic_emmc_partitions`
  (`amlogic-s905y2.bin`) and `magicavoxel_vox` (`ball.vox`). The sample files of the Kaitai project can contain data of
  their authors (personal data in the sense of the GDPR, for example names in the `.license` files); they are used as
  they are published and are not part of this repository. Each input was parsed by the Python parser first, to see that
  it is a valid input.
- **The other 37 generated formats have no input** (no input was made for them in this run): `archive/android_img`,
  `archive/cpio_old_le`, `archive/lzh`, `archive/respack`, `cad/monomakh_sapr_chg`, `executable/uefi_te`,
  `filesystem/luks`, `filesystem/lvm2`, `filesystem/vfat`, `filesystem/vmware_vmdk`,
  `game/heroes_of_might_and_magic_agg`, `game/heroes_of_might_and_magic_bmp`, `game/quake_mdl`, `game/warcraft_2_pud`,
  `geospatial/shapefile_index`, `geospatial/shapefile_main`, `image/pcx`, `image/pcx_dcx`, `image/xwd`,
  `log/hashcat_restore`, `log/sudoers_ts`, `log/windows_evt_log`, `media/android_opengl_shaders_cache`,
  `media/genmidi_op2`, `media/tracker_modules/s3m`, `media/vp8_duck_ivf`, `network/bitcoin_transaction`,
  `network/dime_message`, `network/some_ip/some_ip_sd`, `network/some_ip/some_ip_sd_entries`,
  `network/some_ip/some_ip_sd_options`, `network/tls_client_hello`, `scientific/spectroscopy/avantes_roh60`,
  `security/efivar_signature_list`, `windows/regf`, `windows/windows_lnk_file`, `windows/windows_shell_items`.
- The script was given the 36 descriptions as a flat directory (`--formats`; the descriptions of the gallery were copied
  with their imports, with one change: the key `ks-version` was removed, because the dump program of the script does not
  set the version of the compiler and fails with `None.get` in `MetaSpec.fromYaml` for a description that has the key;
  it does not change what is generated). `wmf` was left out: the Python target generates a syntax error for it (the enum
  `bin_raster_op` has a member `not`, and the generated class has `not = 6`, which is a keyword of Python), so there is
  no Python parser to compare with. That makes **35 formats compared**. The script mutates the seed input 200 times
  (fixed seed), so every format has 201 inputs.

The two runs (the directories of the runs are `dp_plain` and `dp_full` in the scratch directory of this work):

| Run | Formats | Inputs | Parsed by both | Both fail | Leaves compared | Differences |
|---|---|---|---|---|---|---|
| `diff-python.sh` | 35 compared | 7035 | 3888 | 3147 | 521186 | 0 |
| `diff-python.sh --set --build` | 34 compared, 1 skipped | 6834 | 3812 | 3022 | 518146 | 0 in the parse, 43 in the writer (below) |

In the first run no input is parsed by one parser and not by the other (the classes "only Ada fails", "only Python
fails", "values differ", "Ada exception" and "no result" are all 0), and no difference is "known". In the second run
`webp` is skipped, since the backend rejects it with `--read-write`; the others are as in the first run. The checks of
the second run:

| Check | Result |
|---|---|
| `Write`: Ada writes where the parse is accepted | ok 3957, known 140 (`ftl_dat` 90 and `id3v1_1` 50: the class `instance-not-parsed`), different 0 |
| Ada dump of the written bytes equals the dump of the input | ok 3819, skipped 138 |
| Python dump of the bytes of Ada equals it | ok 3819, skipped 138 |
| `Write` of the written bytes gives the same bytes (idempotent) | ok 3957 |
| Python writes the same bytes as Ada | ok 3746, **different 43**, skipped 168 |
| Setters: `Check` holds, the value is written | 34734 combinations, `Check` holds 29677 and fails 5057; write, reread, input and `py-reread` ok for all 29677 |
| Setters: `Check` and the `_check` of Python agree | ok 32831, known 382 (the rules of the script), different 0, skipped 1521 |
| Setters: Python writes the same bytes | ok 29040, different 0, skipped 5694 |
| Builders: 12 of the 34 formats have a builder | 1493 inputs built; `build`, `bytes`, `ada-reread`, `py-reread` ok for all 1493; 2464 inputs of the 22 formats without a builder were not built |

Every difference that the runs found:

1. **`wmf` cannot be compared**: the Python target generates `not = 6` (an enum member named like a keyword) and the
   module does not import (`SyntaxError`). A defect of the Python target, not of the Ada backend. Found by running the
   Python parser, not by the script.
2. **`hccap`, 43 inputs, `py-bytes`** (the bytes of the writers): Ada writes zeros where Python writes the bytes of
   the input, at 19 different offsets, all inside the 256 bytes of `eapol_buffer` (`type: eapol_dummy`, `size: 256`,
   where `eapol_dummy` is the empty type `{}`). The description has a parse instance `eapol` with `io:
   eapol_buffer._io`, `pos: 0` and `size: len_eapol`, which reads the window. This is the limit that `docs/codegen.md`
   ("Writing", "Not written") describes: a parse instance with an `io` other than the stream of its type is not
   written, and the round trip compares the instances only where they are written, so the checks of the script that
   read the written bytes again pass. For the user of this format it means that `Write` gives a file without the EAPOL
   frame, and nothing says so: the only bytes of the frame are those of the instance. The seed input has zeros
   there, so only mutated inputs show it. No rule of `KNOWN_WRITE_DIFFERENCES` covers it (the suite has no such
   format; the closest rule, `instance-bytes-of-input`, is the other direction). Kept in `dp_full/diffs-write/hccap/`.
   What to decide before 1.0.0: write such an instance, or let `Write` not exist (or fail) for a type that has one.
3. **`webp` is skipped** in the second run: rejected with `--read-write` (`contents` with a condition).

Differences of the parse: none, in 7035 and 6834 inputs. What this does not show: 37 formats of the 73 have no input;
the synthetic inputs reach only the structure the generator wrote and what 200 mutations of it reach (the column "Leaves
(seed)" of `dp_plain/results.md` is the number of values of the seed input: from 1 for `bytes_with_io` to 3019 for
`magicavoxel_vox`; 32 of the 35 are below 60), so formats with large tables or deep nesting were not exercised.

## Setters and builders of the generated formats

The 71 formats that are generated with `--read-write` have 399 types (a type is a nested package with a `T`, the
top-level type of a description included). The counts are made from the generated `.ads` files of the run (a type has a
setter when its package declares a `Set_...` procedure, a builder when it has a `Builder` package):

| | types | of 399 |
|---|---|---|
| with at least one setter | 245 | 61 % |
| without a setter | 154 | 39 % |
| with a `Builder` package | 253 | 63 % |
| without a builder | 146 | 37 % |
| setter procedures in all | 911 | |

For the 71 top-level types: 26 have a setter and 17 a builder. 7 formats have no setter in any of their types
(`archive/xar`, `common/bytes_with_io`, `common/utf8_string`, `filesystem/luks`, `game/heroes_of_might_and_magic_agg`,
`machine_code/code_6502`, `network/hccap`) and 11 formats have no builder in any (`archive/android_bootldr_asus`,
`cad/monomakh_sapr_chg`, `common/utf8_string`, `filesystem/luks`, `log/hashcat_restore`, `machine_code/code_6502`,
`media/android_opengl_shaders_cache`, `media/au`, `media/ogg`, `network/websocket`,
`scientific/spectroscopy/avantes_roh60`).

Every type without a builder has a comment "There is no Builder:" with the reason; the 146 comments say, by the reason
of the type itself (89 types) or by a field whose type has none (57 types; the reason is then the one of that type):

| Reason in the comment | Types by itself | By a field of another type |
|---|---|---|
| parse instances | 24 | 10 |
| a `switch-on` field with cases that are not integers (or with a case that is not a nested value) | 18 | 15 |
| values from outside: a parameter used as a whole, or a value of an enclosing type | 13 | 10 |
| an `if`, size or count that uses `_io`, which a builder has no stream for | 7 | 6 |
| the `if` of a field that reads more than the integers before it | 7 | 3 |
| a `repeat-until` field (and other fields that the builder cannot name) | 7 | 5 |
| a repeated field whose elements are not numbers of a fixed size or nested values | 7 | 2 |
| a type in a cycle | 2 | 2 |
| a field named like a member of the builder | 2 | 2 |
| bytes or a string with a terminator of several bytes, or with `size` and a terminator or padding | 1 | 1 |
| a method on bytes or a string | 1 | 1 |

(The raw lines are in `nobuilder.txt` of the run; the two columns add up to 89 and 57, and the classes were merged from
the wording of the comments, which wrap and differ in the names of the fields.)

The 229 comments "It has no setter: ..." (one for each type or field that has none; they are the reasons of the 154
types without a setter and of fields of types that have some) say:

| Reason in the comment | Comments |
|---|---|
| the type has parse instances | 66 |
| the field is read by a construct that `Check` does not state (a `size`, `if`, `repeat-expr` or the like of another field, or a read through `_parent` or `_root`) | 58 |
| a type nested in it has parse instances, which read the bytes of its stream by position | 38 |
| the type has a `switch-on` field, or another construct of the kind named in the comment | 32 |
| the type reads values of other types (parameters, `_parent`, `_root`) | 20 |
| the type is part of a cycle | 7 |
| the type has a method on bytes or a string | 4 |

(The raw lines are in `nosetter.txt`.) The comparison of the setters and builders with the Python target is in the next
section ("Comparison with the Python target"): the setters were set and written in 29677 combinations without a
difference, and the builders rebuilt the bytes of `Write` in 1493 inputs of 12 formats without a difference.

## Limits of the method

- **Estimates.** The effort and the fit of every group, and the statement of which groups fit the zero-copy model, are
  readings of the generator and of `docs/codegen.md`; no change was tried. The numbers of formats (per group, alone, in
  the cover) are measured, but see the next points.
- **A group can hide another.** The reduction removes a construct by the least destructive change it finds, and one
  attribute can have two reasons (it is rejected for the first; the second shows when the first is gone). The reduction
  continues until the description generates and records the new messages, so it finds those, but a change that removes
  more than the reason (a `type` removed from a field that also has a `size`) can hide what would have come next. The
  groups of a format are the groups found, a lower bound of what the format needs.
- **Stuck reductions.** 16 formats did not reduce to a description that generates (`archive/rpm`, `database/sqlite3`,
  `executable/elf`, `executable/mach_o`, `executable/mach_o_fat`, `executable/microsoft_pe`, `filesystem/tplink_minifs`,
  `firmware/broadcom_trx`, `image/exif`, `image/jpeg`, `image/png`, `macos/resource_compression/dcmp_0`,
  `macos/resource_compression/dcmp_1`, `macos/resource_compression/dcmp_2`, `media/id3v2_4`, `ml/gguf`). For them the
  table of formats says "(at least)"; the last message of each is a construct for which no variant of the attribute was
  found that removes it (a repeated field of a nested value read from an instance, a value instance that is an array,
  ...), and the formats count as free in the cover when those groups are removed, which may not be enough.
- **Artifacts of a reduction.** A reduction can create a reject that the description does not have: when the `type` of a
  field is removed or a `switch-on` is collapsed, a type can become unused and the backend then says that `_parent` is
  used in a type that no field has as its type (or the front end cannot derive the `_parent` type). Such messages were
  dropped (10 of them), they are not groups. `firmware/broadcom_trx` ended with that front-end error.
- **Several messages of one text.** Where one message appears in several attributes the bisection over a prefix of them
  is imprecise (a count criterion is used: the message count must fall); a place can be found a step late.
- **The file of a place.** The compiler does not name the file of a place; the reduction takes the file from the import
  closure (the file where the changed attribute is). A format whose reason is in an import counts for the importing
  format.
- **The first message.** The "First" column counts the first message of the backend in the survey; the groups after the
  first are known only through the reduction.
- **The cover is a heuristic** and treats the groups as independent: removing a group frees a format only if its other
  groups are removed too; a change that supports a group can also change what another needs (a heap variant makes
  several groups disappear at once).
- **The Python comparison** compares 35 of the 73 generated formats (36 have an input; `wmf` cannot be compared). The
  other 37 (listed in its section) have none here: the gallery has no data files. The inputs are synthetic (a generator
  written for this run) or files of the public repository `kaitai_struct_samples`; the synthetic ones reach the
  structure that the generator writes and what the 200 mutations of each reach, not what real files have.
- **Proof of the generated code** was run for the three formats that are not clean, plain and with `--read-write`, at
  `--level=1 --timeout=5` with the proof cache; the other 70 formats were not proved again here, their state is that of
  `SURVEY.md`.
- **Tools.** The reduction program, the generator of the inputs and the scripts that count are not part of the
  repository; the numbers of this document are those of the runs, which are kept in the scratch directory of this work.
