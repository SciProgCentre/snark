package space.kscience.snark.pdf

import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSArray
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.cos.COSString
import org.apache.pdfbox.pdmodel.PDDocumentInformation
import org.apache.pdfbox.pdmodel.common.PDMetadata
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Severity
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.GregorianCalendar
import java.util.TimeZone

// LLM generated code: the metadata of the PDF after printing (R0-08 T5)

private fun xml(text: String): String =
    text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** An XMP packet with the same metadata as the document information, without the time of the build. */
private fun xmp(title: String?, authors: List<String>, language: String, keywords: String?, producer: String?, date: String?) =
    buildString {
        append("<?xpacket begin=\"﻿\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n")
        append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n")
        append("<rdf:Description rdf:about=\"\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" ")
        append("xmlns:pdf=\"http://ns.adobe.com/pdf/1.3/\" xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\">\n")
        title?.let { append("<dc:title><rdf:Alt><rdf:li xml:lang=\"x-default\">${xml(it)}</rdf:li></rdf:Alt></dc:title>\n") }
        if (authors.isNotEmpty()) append("<dc:creator><rdf:Seq>${authors.joinToString("") { "<rdf:li>${xml(it)}</rdf:li>" }}</rdf:Seq></dc:creator>\n")
        append("<dc:language><rdf:Bag><rdf:li>${xml(language)}</rdf:li></rdf:Bag></dc:language>\n")
        keywords?.let { append("<pdf:Keywords>${xml(it)}</pdf:Keywords>\n") }
        producer?.let { append("<pdf:Producer>${xml(it)}</pdf:Producer>\n") }
        append("<xmp:CreatorTool>SNARK</xmp:CreatorTool>\n")
        date?.let { append("<xmp:CreateDate>$it</xmp:CreateDate><xmp:ModifyDate>$it</xmp:ModifyDate>\n") }
        append("</rdf:Description></rdf:RDF></x:xmpmeta>\n<?xpacket end=\"w\"?>")
    }

/**
 * Writes the metadata of the [request] into the PDF [file]: title, authors, abstract, keywords and language in the
 * package language, the manifest `date` as the creation and modification date (no date if the manifest has none,
 * never the time of the build), an XMP packet with the same values, and a document id derived from the version hash
 * of the package. The engine's producer is kept.
 */
public fun writePdfMetadata(file: Path, request: PdfRequest): List<Diagnostic> {
    val pkg = request.pkg.descriptor
    val main = pkg.language ?: "en"
    val diagnostics = mutableListOf<Diagnostic>()
    val dateText = pkg.meta["date"].string
    val date = dateText?.let {
        try {
            LocalDate.parse(it)
        } catch (e: DateTimeParseException) {
            diagnostics += Diagnostic(
                "pdf.metadata", Severity.WARNING, "The manifest date '$it' is not a date; the PDF has no date.", null,
                hint = "Write the date as `YYYY-MM-DD`.",
            )
            null
        }
    }
    val title = pkg.title?.resolve(main)
    val authors = pkg.contributors.mapNotNull { it.name.resolve(main) }
    val keywords = pkg.keywords?.resolve(main)?.joinToString(", ")

    Loader.loadPDF(file.toFile()).use { pdf ->
        val producer = pdf.documentInformation?.producer
        pdf.documentInformation = PDDocumentInformation().apply {
            this.title = title
            if (authors.isNotEmpty()) author = authors.joinToString("; ")
            subject = pkg.abstract?.resolve(main)
            this.keywords = keywords
            creator = "SNARK"
            this.producer = producer
            date?.let {
                val calendar = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                    clear()
                    set(it.year, it.monthValue - 1, it.dayOfMonth)
                }
                creationDate = calendar
                modificationDate = calendar
            }
        }
        pdf.documentCatalog.language = main
        pdf.documentCatalog.metadata = PDMetadata(pdf).apply {
            importXMPMetadata(xmp(title, authors, main, keywords, producer, date?.toString()).toByteArray(Charsets.UTF_8))
        }
        // the same package version gives the same document id
        val id = MessageDigest.getInstance("SHA-256").digest("${request.pkg.versionHash}:${request.variant}".toByteArray()).copyOf(16)
        pdf.document.trailer.setItem(COSName.ID, COSArray().apply { add(COSString(id)); add(COSString(id)) })

        val temporary = Files.createTempFile(file.toAbsolutePath().parent, "pdf", ".tmp")
        try {
            pdf.save(temporary.toFile())
        } catch (e: Exception) {
            Files.deleteIfExists(temporary)
            throw e
        }
        // the file is closed by `use` before it is replaced
        return@use temporary
    }.let { temporary -> Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING) }
    return diagnostics
}
