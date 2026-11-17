package space.kscience.snark.jats

import org.xml.sax.ErrorHandler
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Severity
import java.nio.file.Path
import javax.xml.XMLConstants
import javax.xml.transform.stream.StreamSource
import javax.xml.validation.Schema
import javax.xml.validation.SchemaFactory

// LLM generated code: validation of JATS XML against the bundled schema (R0-09 T2)

/** Code of a diagnostic for XML that does not conform to the JATS schema. */
public const val JATS_SCHEMA_CODE: String = "jats.schema"

private const val SCHEMA_RESOURCE = "schema/JATS-journalpublishing1-4-mathml3.xsd"

/**
 * The JATS 1.4 Journal Publishing schema with MathML 3, read from the resources of this module. Its modules are
 * read from the same place; nothing is loaded from the network.
 */
private val jatsSchema: Schema by lazy {
    val url = JatsOptions::class.java.getResource(SCHEMA_RESOURCE) ?: error("Resource $SCHEMA_RESOURCE is not found")
    SchemaFactory.newDefaultInstance().apply {
        setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "jar,file")
        setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
    }.newSchema(url)
}

/**
 * Validates the XML [file] against the bundled JATS 1.4 Journal Publishing schema (MathML 3). Each problem is a
 * [JATS_SCHEMA_CODE] diagnostic with its line and column; a file that is not well-formed gives one error.
 *
 * @return no diagnostics if the file is valid
 */
public fun validateJats(file: Path): List<Diagnostic> {
    val diagnostics = mutableListOf<Diagnostic>()
    fun report(severity: Severity, e: SAXParseException) {
        diagnostics += Diagnostic(
            JATS_SCHEMA_CODE, severity, "Line ${e.lineNumber}, column ${e.columnNumber}: ${e.message}", null,
            hint = "The writer produced XML that JATS 1.4 does not allow; report it with the package.",
        )
    }
    val validator = jatsSchema.newValidator().apply {
        setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
        setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
        errorHandler = object : ErrorHandler {
            override fun warning(exception: SAXParseException) = report(Severity.WARNING, exception)
            override fun error(exception: SAXParseException) = report(Severity.ERROR, exception)
            override fun fatalError(exception: SAXParseException) = throw exception
        }
    }
    try {
        validator.validate(StreamSource(file.toFile()))
    } catch (e: SAXParseException) {
        report(Severity.ERROR, e)
    } catch (e: SAXException) {
        diagnostics += Diagnostic(JATS_SCHEMA_CODE, Severity.ERROR, e.message ?: "The file can't be validated.", null)
    }
    return diagnostics
}
