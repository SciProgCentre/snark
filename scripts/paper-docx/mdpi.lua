-- LLM generated code: Pandoc filter that turns the built HTML of a SNARK paper into a manuscript in the MDPI Word
-- template (paragraph styles MDPI_*), with the front and back matter taken from the package manifest.
--
-- Input: `pandoc <build>/html/index.html -f html --metadata-file <package>/document.yaml --lua-filter mdpi.lua
-- --reference-doc <MDPI template>.docx -t docx`. Numbers of figures, tables and statements are those of the build.
-- MDPI numbers sections within their parent ("2.1."), while SNARK counts subsections through the whole paper, so the
-- filter numbers the headings itself and gives references to sections the same numbers.

local stringify = pandoc.utils.stringify

local STATEMENTS = {
  definition = true, proposition = true, theorem = true, lemma = true, corollary = true,
  assumption = true, example = true, remark = true, conjecture = true,
}
local HEADINGS = { [2] = 'MDPI_2.1_heading1', [3] = 'MDPI_2.2_heading2', [4] = 'MDPI_2.3_heading3' }

local function styled(style, blocks)
  return pandoc.Div(blocks, { ['custom-style'] = style })
end

local function attribute(el, key)
  return el.attributes[key] or el.attributes['data-' .. key]
end

local function has_class(el, class)
  for _, c in ipairs(el.classes) do if c == class then return true end end
  return false
end

-- the localized value of a manifest field: a map of languages or a plain value
local function localized(value)
  if value == nil then return nil end
  if type(value) == 'table' and value.en ~= nil then return value.en end
  return value
end

-- hierarchical numbers of the numbered headings, by the key of their label, in the order of the document
local numbers = {}
local function collect(doc)
  local counters = {}
  doc:walk {
    Header = function(header)
      local key
      header.content:walk { Link = function(link)
        if has_class(link, 'snark-label') and link.identifier ~= '' then key = key or link.identifier end
      end }
      if key and header.level >= 2 then
        counters[header.level] = (counters[header.level] or 0) + 1
        for level = header.level + 1, 6 do counters[level] = nil end
        local parts = {}
        for level = 2, header.level do parts[#parts + 1] = tostring(counters[level] or 0) end
        numbers[key] = table.concat(parts, '.')
      end
    end,
  }
end

local function is_section(counter) return counter ~= nil and counter:match('^section') ~= nil end

-- links become their text: a manuscript for submission has no internal hyperlinks; section numbers become full ones
local function inline_links(inlines)
  return inlines:walk {
    Link = function(link)
      local counter = attribute(link, 'snark-counter')
      if has_class(link, 'snark-label') and is_section(counter) then
        return pandoc.Str(numbers[link.identifier] or stringify(link.content))
      end
      if has_class(link, 'snark-ref') and is_section(counter) then
        local number = numbers[(link.target:gsub('^#', ''))]
        if number then return pandoc.Str(number) end
      end
      if link.target:match('^#') then return link.content end
      return nil
    end,
    Span = function(span)
      if has_class(span, 'snark-backrefs') then return {} end
      -- the citation style marks italics and bold with inline styles, which Pandoc does not read
      local style = span.attributes.style or ''
      local content = span.content
      if style:match('font%-style:%s*italic') then content = { pandoc.Emph(content) } end
      if style:match('font%-weight:%s*bold') then content = { pandoc.Strong(content) } end
      if style ~= '' then return content end
      return nil
    end,
  }
end

-- the counter of a paragraph that opens with a bold label, such as "Definition 3." or "Proof of Proposition 1."
local function opening(para)
  local first = para.content[1]
  if not first or first.t ~= 'Strong' then return nil end
  local text = stringify(first)
  if text:match('^Proof') then return 'proof' end
  local counter
  first:walk { Link = function(link)
    if has_class(link, 'snark-label') then counter = counter or attribute(link, 'snark-counter') end
  end }
  return counter
end

local function paragraph_style(para)
  local counter = opening(para)
  if counter == 'proof' then return 'MDPI_8.3_proof' end
  if counter and STATEMENTS[counter] then return 'MDPI_8.2_theorem' end
  return 'MDPI_3.1_text'
end

-- the blocks of a caption as one paragraph's inlines
local function caption_inlines(caption)
  local out = pandoc.Inlines {}
  for i, block in ipairs(caption.long) do
    if i > 1 then out:insert(pandoc.Space()) end
    if block.content then out:extend(block.content) end
  end
  return out
end

-- paragraphs of a table cell or a list item, each in the given style
local function restyle(blocks, style)
  local out = pandoc.Blocks {}
  for _, block in ipairs(blocks) do
    if block.t == 'Para' or block.t == 'Plain' then
      out:insert(styled(style, { pandoc.Para(inline_links(block.content)) }))
    else
      out:insert(block)
    end
  end
  return out
end

local function table_cells(tbl, style)
  local function cells(rows)
    for _, row in ipairs(rows) do
      for _, cell in ipairs(row.cells) do cell.contents = restyle(cell.contents, style) end
    end
  end
  cells(tbl.head.rows)
  for _, body in ipairs(tbl.bodies) do cells(body.head); cells(body.body) end
  cells(tbl.foot.rows)
  return tbl
end

local function list_items(list, style)
  local out = pandoc.Blocks {}
  for _, item in ipairs(list.content) do out:extend(restyle(item, style)) end
  return out
end

local function label_para(style, label, text)
  local inlines = pandoc.Inlines { pandoc.Strong { pandoc.Str(label) }, pandoc.Space() }
  inlines:extend(pandoc.Inlines(text))
  return styled(style, { pandoc.Para(inlines) })
end

-- article type, title, authors with their affiliations, abstract and keywords
local function front_matter(meta)
  local blocks = pandoc.Blocks {}
  local kind = stringify(meta.type or '')
  blocks:insert(styled('MDPI_1.1_article_type', { pandoc.Para { pandoc.Str(kind == 'review-article' and 'Review' or 'Article') } }))
  blocks:insert(styled('MDPI_1.2_title', { pandoc.Para(pandoc.Inlines(stringify(localized(meta.title) or ''))) }))

  local affiliations, index, authors = {}, {}, pandoc.Inlines {}
  local contributors = meta.contributors or {}
  local corresponding
  for i, person in ipairs(contributors) do
    local marks = {}
    for _, aff in ipairs(person.affiliations or {}) do
      local name = stringify(localized(aff.name) or aff)
      if not index[name] then affiliations[#affiliations + 1] = name; index[name] = #affiliations end
      marks[#marks + 1] = tostring(index[name])
    end
    local mark = table.concat(marks, ',')
    if person.corresponding == true or stringify(person.corresponding or '') == 'true' then
      mark = mark .. ',*'
      corresponding = stringify(person.email or '')
    end
    if i > 1 then
      authors:extend(pandoc.Inlines(i == #contributors and ' and ' or ', '))
    end
    authors:extend(pandoc.Inlines(stringify(person.name)))
    authors:insert(pandoc.Superscript { pandoc.Str(mark) })
  end
  blocks:insert(styled('MDPI_1.3_authornames', { pandoc.Para(authors) }))
  local affs = pandoc.Blocks {}
  for i, name in ipairs(affiliations) do
    local line = pandoc.Inlines { pandoc.Superscript { pandoc.Str(tostring(i)) }, pandoc.Space() }
    line:extend(pandoc.Inlines(name))
    affs:insert(pandoc.Para(line))
  end
  if corresponding and corresponding ~= '' then
    affs:insert(pandoc.Para(pandoc.Inlines('* Correspondence: ' .. corresponding)))
  end
  blocks:insert(styled('MDPI_1.6_affiliation', affs))
  blocks:insert(label_para('MDPI_1.7_abstract', 'Abstract:', stringify(localized(meta.abstract) or '')))
  local keywords = {}
  for _, k in ipairs(localized(meta.keywords) or {}) do keywords[#keywords + 1] = stringify(k) end
  blocks:insert(label_para('MDPI_1.8_keywords', 'Keywords:', table.concat(keywords, '; ')))
  return blocks
end

-- the declarations of the manifest in the order and with the titles of the MDPI template
local function back_matter(meta)
  local d = meta.declarations or {}
  local blocks = pandoc.Blocks {}
  local function add(label, value)
    if value ~= nil and stringify(value) ~= '' then
      blocks:insert(label_para('MDPI_6.2_back_matter', label, stringify(value)))
    end
  end
  add('Author Contributions:', d.contributions)
  add('Funding:', d.funding)
  add('Institutional Review Board Statement:', d.ethics)
  add('Informed Consent Statement:', d.consent)
  add('Data Availability Statement:', d.dataAvailability)
  -- MDPI places the statement on generative AI in the acknowledgments
  local thanks = {}
  if d.acknowledgments then thanks[#thanks + 1] = stringify(d.acknowledgments) end
  if d.ai and d.ai.statement then thanks[#thanks + 1] = stringify(d.ai.statement) end
  if #thanks > 0 then add('Acknowledgments:', table.concat(thanks, ' ')) end
  add('Conflicts of Interest:', d.conflicts)
  return blocks
end

function Pandoc(doc)
  collect(doc)
  local out = front_matter(doc.meta)
  local section -- the current unnumbered section of the back matter: 'abbreviations' or 'references'

  local function convert(blocks)
    local result = pandoc.Blocks {}
    for _, block in ipairs(blocks) do
      if block.t == 'Header' then
        local title = stringify(block.content)
        if block.level == 1 then
          -- the title of the page: the front matter has it
        elseif title == 'Abbreviations' then
          section = 'abbreviations'
          result:extend(back_matter(doc.meta))
          result:insert(styled('MDPI_6.2_back_matter', { pandoc.Para { pandoc.Strong(block.content) } }))
        elseif title == 'References' then
          section = 'references'
          result:insert(styled('MDPI_2.1_heading1', { pandoc.Para(block.content) }))
        else
          section = nil
          local content = inline_links(block.content)
          -- MDPI writes a dot after the number of a section: "2.3. Title"
          if content[1] and content[1].t == 'Str' and content[1].text:match('^[%d.]+$') then
            content[1] = pandoc.Str(content[1].text .. '.')
          end
          result:insert(styled(HEADINGS[block.level] or 'MDPI_2.3_heading3', { pandoc.Para(content) }))
        end
      elseif block.t == 'Para' or block.t == 'Plain' then
        local style = section == 'abbreviations' and 'MDPI_6.2_back_matter' or paragraph_style(block)
        result:insert(styled(style, { pandoc.Para(inline_links(block.content)) }))
      elseif block.t == 'Figure' then
        local content = pandoc.Blocks(block.content)
        local tbl
        content:walk { Table = function(t) tbl = tbl or t end }
        local cap = inline_links(caption_inlines(block.caption))
        if tbl then
          result:insert(styled('MDPI_4.1_table_caption', { pandoc.Para(cap) }))
          result:insert(table_cells(tbl:walk { Inlines = inline_links }, 'MDPI_4.2_table_body'))
        else
          local images = pandoc.Inlines {}
          content:walk { Image = function(img) images:insert(img) end }
          result:insert(styled('MDPI_5.2_figure', { pandoc.Para(images) }))
          result:insert(styled('MDPI_5.1_figure_caption', { pandoc.Para(cap) }))
        end
      elseif block.t == 'Table' then
        if section == 'abbreviations' then
          -- a list of abbreviations has no header row: its first row is an abbreviation like the others
          local body = block.bodies[1]
          if body then
            local rows = pandoc.List {}
            rows:extend(block.head.rows)
            rows:extend(body.body)
            body.body = rows
            block.head.rows = pandoc.List {}
          end
        end
        result:insert(table_cells(block:walk { Inlines = inline_links }, 'MDPI_4.2_table_body'))
      elseif block.t == 'BulletList' then
        result:extend(convert(list_items(block, 'MDPI_3.8_bullet')))
      elseif block.t == 'OrderedList' then
        result:extend(convert(list_items(block, 'MDPI_3.7_itemize')))
      elseif block.t == 'Div' and has_class(block, 'snark-bibliography') then
        block:walk { OrderedList = function(list)
          for _, item in ipairs(list.content) do
            for _, b in ipairs(item) do
              if b.content then result:insert(styled('MDPI_8.1_references', { pandoc.Para(inline_links(b.content)) })) end
            end
          end
        end }
      elseif block.t == 'Div' and block.attributes['custom-style'] then
        result:insert(block)
      elseif block.t == 'Div' then
        result:extend(convert(block.content))
      elseif block.t == 'BlockQuote' then
        result:extend(convert(block.content))
      else
        result:insert(block)
      end
    end
    return result
  end

  out:extend(convert(doc.blocks))
  -- the manifest is not the metadata of the Word file: a title there would be written again above the front matter
  return pandoc.Pandoc(out, pandoc.Meta {})
end
