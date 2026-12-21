import {defineConfig} from 'vite';
import fs from 'node:fs';
export default defineConfig({base:'./',define:{__APP_VERSION__:JSON.stringify(JSON.parse(fs.readFileSync('package.json')).version)},build:{target:'es2022'}});
