import { readFileSync, writeFileSync } from 'fs'
import { join, dirname } from 'path'
import { fileURLToPath } from 'url'

const dir = dirname(fileURLToPath(import.meta.url))
const path = join(dir, '..', 'src', 'views', 'ChatView.vue')
let s = readFileSync(path, 'utf8')
const re = /<el-tag[\s\S]*?v-for="d in boundDocs"[\s\S]*?<\/el-tag>/
const neu = `<el-tag
            v-for="d in boundDocs"
            :key="d.docId"
            size="small"
            :type="d.available === false ? 'danger' : 'info'"
          >
            {{ d.filename }}{{ d.available === false ? '\uFF08\u5DF2\u5220\u9664\uFF09' : '' }}
          </el-tag>`
if (!re.test(s)) {
    console.error('pattern not found')
    process.exit(1)
}
s = s.replace(re, neu)
writeFileSync(path, s, 'utf8')
console.log('patched', s.includes('\u5DF2\u5220\u9664'))
