-- LLM generated code: checks of a DOCX manuscript made by scripts/paper-docx.sh against the HTML it was made from.
-- Usage: pandoc lua check.lua <file.docx> <index.html>. Exits with 1 if a check fails:
--   every paragraph with text has an MDPI paragraph style;
--   sections are numbered 1., 1.1., 2., 2.1. ... without gaps;
--   the numbers of references, tables and figures are those of the HTML.
-- Texts "[AUTHORS: ...]" that are still in the manuscript are listed as warnings.
local docx, html = arg[1], arg[2]

local function read(path)
  local file = assert(io.open(path, 'rb'))
  local content = file:read('a')
  file:close()
  return content
end

local xml
for _, entry in ipairs(pandoc.zip.Archive(read(docx)).entries) do
  if entry.path == 'word/document.xml' then xml = entry:contents() end
end
local page = read(html)

-- the first n characters of a text (UTF-8)
local function short(text, n)
  local stop = utf8.offset(text, n + 1)
  return stop and text:sub(1, stop - 1) or text
end

local failures = {}
local function fail(message) failures[#failures + 1] = message end
local function count(text, pattern)
  local n = 0
  for _ in text:gmatch(pattern) do n = n + 1 end
  return n
end

-- the paragraphs with their style and text
local paragraphs = {}
for p in xml:gmatch('<w:p[ >].-</w:p>') do
  local text = {}
  for t in p:gmatch('<w:t>(.-)</w:t>') do text[#text + 1] = t end
  for t in p:gmatch('<w:t [^>]*>(.-)</w:t>') do text[#text + 1] = t end
  paragraphs[#paragraphs + 1] = { style = p:match('<w:pStyle w:val="([^"]+)"') or '', text = table.concat(text) }
end

-- 1. styles
local unstyled = {}
for _, p in ipairs(paragraphs) do
  if p.text:match('%S') and not p.style:match('^MDPI') then
    unstyled[#unstyled + 1] = string.format('%s: %s', p.style == '' and '(no style)' or p.style, short(p.text, 60))
  end
end
if #unstyled > 0 then fail(#unstyled .. ' paragraphs without an MDPI style, first: ' .. unstyled[1]) end

-- 2. section numbers
local LEVELS = { MDPI21heading1 = 1, MDPI22heading2 = 2, MDPI23heading3 = 3 }
local counters = {}
for _, p in ipairs(paragraphs) do
  local level = LEVELS[p.style]
  local number = level and p.text:match('^([%d.]+)%. ')
  if number then
    counters[level] = (counters[level] or 0) + 1
    for deeper = level + 1, 3 do counters[deeper] = nil end
    local expected = {}
    for l = 1, level do expected[#expected + 1] = tostring(counters[l] or 0) end
    expected = table.concat(expected, '.')
    if number ~= expected then fail(string.format('section "%s" should be numbered %s', short(p.text, 60), expected)) end
  end
end

-- 3. references, tables and figures
local function compare(what, docx_count, html_count)
  if docx_count ~= html_count then fail(string.format('%d %s in the DOCX, %d in the HTML', docx_count, what, html_count)) end
end
local styled = function(style)
  local n = 0
  for _, p in ipairs(paragraphs) do if p.style == style then n = n + 1 end end
  return n
end
compare('references', styled('MDPI81references'), count(page, '<li id="ref%-'))
compare('tables', count(xml, '<w:tbl>'), count(page, '<table'))
compare('figure captions', styled('MDPI51figurecaption'), count(page, '<figure>'))

-- placeholders for the authors
local placeholders = {}
for _, p in ipairs(paragraphs) do
  for text in p.text:gmatch('%[AUTHORS:[^%]]*%]') do placeholders[#placeholders + 1] = text end
end
if #placeholders > 0 then
  print(string.format('warning: %d [AUTHORS: ...] placeholders remain:', #placeholders))
  for _, text in ipairs(placeholders) do print('  ' .. short(text, 100)) end
end

for _, message in ipairs(failures) do print('error: ' .. message) end
print(string.format('Checked the DOCX: %d paragraphs, %d errors, %d placeholders.', #paragraphs, #failures, #placeholders))
if #failures > 0 then os.exit(1) end
