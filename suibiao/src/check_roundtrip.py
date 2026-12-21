"""核对未编辑的 EAF 导出副本。运行 python check_roundtrip.py 原始.eaf 副本.eaf 视频.mp4"""
import argparse
import xml.etree.ElementTree as ET
from pathlib import Path
from urllib.parse import unquote


def read(path):
    root = ET.parse(path).getroot()
    times = {t.attrib["TIME_SLOT_ID"]: int(t.attrib["TIME_VALUE"])
             for t in root.findall("./TIME_ORDER/TIME_SLOT")}
    tiers, marks = {}, {}
    for tier in root.findall("TIER"):
        name = tier.attrib["TIER_ID"]
        if name in tiers:
            raise ValueError(f"标注层重名 {name}")
        tiers[name] = tier.attrib["LINGUISTIC_TYPE_REF"]
        for row in tier.findall("ANNOTATION"):
            item = row.find("ALIGNABLE_ANNOTATION")
            if item is None:
                raise ValueError(f"{name} 层包含非时间对齐标注")
            attrs = item.attrib
            identifier = attrs["ANNOTATION_ID"]
            if identifier in marks:
                raise ValueError(f"标注 ID 重复 {identifier}")
            marks[identifier] = (name, times[attrs["TIME_SLOT_REF1"]],
                                 times[attrs["TIME_SLOT_REF2"]], item.findtext("ANNOTATION_VALUE"))
    return tiers, marks


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    for arg in ("source", "copy", "video"):
        ap.add_argument(arg, type=Path)
    args = ap.parse_args()
    layers, marks = read(args.source)
    layers2, marks2 = read(args.copy)
    if layers != layers2:
        raise SystemExit("标注层或类型不一致")
    diff = sorted(k for k in marks.keys() | marks2.keys() if marks.get(k) != marks2.get(k))
    if diff:
        raise SystemExit("存在差异的标注 ID：" + ", ".join(diff))
    media = ET.parse(args.copy).find("./HEADER/MEDIA_DESCRIPTOR")
    relative = media.attrib["RELATIVE_MEDIA_URL"]
    if not any((args.copy.parent / p).resolve() == args.video.resolve(strict=True)
               for p in (relative, unquote(relative))):
        raise SystemExit("副本相对路径未指向目标视频")
    prefs = ET.parse(args.copy.with_suffix(".pfsx"))
    order = prefs.findall("./prefList[@key='MultiTierViewer.TierOrder']/String")
    if [x.text for x in order] != list(layers2):
        raise SystemExit("PFSX 层顺序与导出 EAF 不一致")
    print(f"通过：{len(layers)} 层，{len(marks)} 条标注。原文、时间、ID、视频和层顺序已核对。")


if __name__ == "__main__":
    main()
