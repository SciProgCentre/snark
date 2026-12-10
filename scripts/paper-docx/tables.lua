-- LLM generated code: gives the tables of a DOCX written by Pandoc the table styles of the MDPI template.
-- Usage: pandoc lua tables.lua <file.docx>. Pandoc names its table style "Table". A table with a header row becomes a
-- three-line table (MDPI_4.1_three_line_table); one without, such as the list of abbreviations, gets MDPI_table.
local path = arg[1]
local input = assert(io.open(path, 'rb'))
local archive = pandoc.zip.Archive(input:read('a'))
input:close()

local function restyle(tbl)
  if tbl:find('w:firstRow="1"', 1, true) then
    return (tbl:gsub('<w:tblStyle w:val="Table" ?/>', '<w:tblStyle w:val="MDPI41threelinetable"/>'))
  end
  -- MDPI_table has no cell margins: a gap of 0.5 cm keeps a long abbreviation off its expansion
  -- (the margins go before w:tblLook, where the schema of table properties places them)
  tbl = tbl:gsub('<w:tblStyle w:val="Table" ?/>', '<w:tblStyle w:val="MDPItable"/>')
  return (tbl:gsub('<w:tblLook', '<w:tblCellMar><w:right w:w="284" w:type="dxa"/></w:tblCellMar><w:tblLook', 1))
end

local entries = {}
for _, entry in ipairs(archive.entries) do
  if entry.path == 'word/document.xml' then
    local xml = entry:contents():gsub('<w:tbl>.-</w:tbl>', restyle)
    entry = pandoc.zip.Entry(entry.path, xml)
  end
  entries[#entries + 1] = entry
end

local output = assert(io.open(path, 'wb'))
output:write(pandoc.zip.Archive(entries):bytestring())
output:close()
