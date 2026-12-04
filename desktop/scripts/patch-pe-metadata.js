'use strict';

const fs = require('node:fs');
const path = require('node:path');
const { NtExecutable, NtExecutableResource, Resource } = require('resedit');

function parseArgs(argv) {
  const out = { file: '', originalFilename: 'jianqiao-desktop.exe', fileDescription: '', version: '' };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--original-filename' && argv[i + 1]) {
      out.originalFilename = argv[++i];
    } else if (a === '--file-description' && argv[i + 1]) {
      out.fileDescription = argv[++i];
    } else if (a === '--version' && argv[i + 1]) {
      out.version = argv[++i];
    } else if (!a.startsWith('--') && !out.file) {
      out.file = a;
    }
  }
  return out;
}

function patchPeMetadata(opts) {
  const filePath = path.resolve(opts.file);
  if (!fs.existsSync(filePath)) {
    throw new Error(`Executable not found: ${filePath}`);
  }
  const buffer = fs.readFileSync(filePath);
  const exe = NtExecutable.from(buffer, { ignoreCert: true });
  const res = NtExecutableResource.from(exe);
  const viList = Resource.VersionInfo.fromEntries(res.entries);
  const vi = viList.length > 0 ? viList[0] : Resource.VersionInfo.createEmpty();
  const languages = vi.getAllLanguagesForStringValues();
  const lang = languages.length > 0 ? languages[0] : { lang: 0x0409, codepage: 1200 };

  const updates = {};
  if (opts.originalFilename) {
    updates.OriginalFilename = opts.originalFilename;
  }
  if (opts.fileDescription) {
    updates.FileDescription = opts.fileDescription;
  }
  if (opts.version) {
    updates.FileVersion = opts.version;
    updates.ProductVersion = opts.version;
  }
  vi.setStringValues(lang, updates);
  vi.outputToResourceEntries(res.entries);
  res.outputResource(exe);
  fs.writeFileSync(filePath, Buffer.from(exe.generate()));
}

if (require.main === module) {
  const parsed = parseArgs(process.argv.slice(2));
  if (!parsed.file) {
    console.error('Usage: node patch-pe-metadata.js <exe-path> [--original-filename <name>] [--file-description <desc>] [--version <ver>]');
    process.exit(1);
  }
  patchPeMetadata(parsed);
  console.log(`Patched PE VersionInfo on ${parsed.file} (OriginalFilename=${parsed.originalFilename})`);
}

module.exports = { patchPeMetadata };
