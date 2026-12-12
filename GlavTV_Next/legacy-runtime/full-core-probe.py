#!/usr/bin/env python3
"""Offline verification of actual common PHP serialization from the supplied FULL zip.
Only extract a fixed set of common classes into a temporary directory.
Never install provider packs, execute provider methods or import account/session data.
"""
import argparse, pathlib, subprocess, tempfile, zipfile, xml.etree.ElementTree as ET
FILES = ("interfaces/channel.inc", "interfaces/item.inc", "interfaces/mediaMap.inc",
         "interfaces/pager.inc", "interfaces/templatable.inc", "coretools/xml.inc",
         "coretools/parser.inc", "coretools/seen.inc", "tools/parser.inc", "tools/arrayObj.inc",
         "coretools/config.inc", "coretools/logger.inc", "coretools/cache.inc",
         "coretools/commonTools.inc", "coretools/sysinfo.inc")
FIXTURE = """<?php
require 'interfaces/channel.inc';
require 'interfaces/item.inc';
require 'coretools/xml.inc';
$srv='utils';
$cfg=new class { public function get($key,$default=null) {return $default;} };
$lang=new class { public function msg($text) {return $text;} };
$ch=new Channel('Compatibility test');
$ch->setSupportedTemplates('icon-table');
$ch->addSearchSupport('/GlavTV/?srv=example&req=search');
$ch->setPager(new Pager(1,10,3,25));
$item=new Item('Sample','Test');
$item->set(Item::THUMBNAIL,'https://example.org/poster.jpg');
$item->set(Item::QUALITY,'1080p');
$item->set(Item::TRANSLATION,'Original');
$item->addEnclosure('https://example.org/demo.m3u8','application/x-mpegURL');
$ch->addItem($item);
echo XmlTools::toXml($ch);
"""
def run(archive,php):
    with tempfile.TemporaryDirectory(prefix="glavtv-common-core-") as work, zipfile.ZipFile(archive) as z:
        root=pathlib.Path(work)
        for name in FILES:
            entry=z.getinfo("GlavTV_FULL/www/GlavTV/"+name)
            if not 0<entry.file_size<=512*1024: raise ValueError("Unexpected core file size")
            path=root/name
            path.parent.mkdir(parents=True,exist_ok=True)
            path.write_bytes(z.read(entry))
        (root/"probe.php").write_text(FIXTURE,encoding="utf-8")
        p=subprocess.run([php,"-d","display_errors=stderr","probe.php"],cwd=root,check=True,capture_output=True,timeout=20)
        page=ET.fromstring(p.stdout)
        assert page.tag=="channel"
        assert page.findtext("title")=="Compatibility test"
        assert page.findtext("pager/total")=="25"
        assert page.findtext("items/item/quality")=="1080p"
        assert page.findtext("items/item/translation")=="Original"
        assert page.find("items/item/enclosures/enclosure").get("url")=="https://example.org/demo.m3u8"
        assert page.findtext("searchUrl")=="/GlavTV/?srv=example&req=search"
        print("ORIGINAL_FULL_CORE_SERIALIZER_OK",len(FILES),"unchanged common PHP files")
        print(subprocess.check_output([php,"-r","echo PHP_VERSION;"],text=True))
if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("--archive",required=True,type=pathlib.Path)
    p.add_argument("--php",default="php")
    a=p.parse_args()
    run(a.archive,a.php)
