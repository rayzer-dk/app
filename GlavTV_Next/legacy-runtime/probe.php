<?php
// Execute the actual serializer imported from the user's APK, not a reimplementation.
declare(strict_types=1);
$root = getenv('GLAVTV_RUNTIME');
if (!$root || !chdir($root . '/www/GlavTV')) exit(1);
require 'interfaces/channel.inc';
require 'interfaces/item.inc';
require 'coretools/xml.inc';
$srv = 'utils';
$cfg = new class { public function get($key, $default = null) { return $default; } };
$lang = new class { public function msg($text) { return $text; } };
$ch = new Channel('Compatibility test');
$ch->setSupportedTemplates('icon-table');
$ch->addSearchSupport('/GlavTV/?srv=example&req=search');
$ch->setPager(new Pager(1, 10, 3, 25));
$item = new Item('Sample', 'Test');
$item->set(Item::THUMBNAIL, 'https://example.org/poster.jpg');
$item->addEnclosure('https://example.org/demo.m3u8', 'application/x-mpegURL');
$ch->addItem($item);
echo XmlTools::toXml($ch);
