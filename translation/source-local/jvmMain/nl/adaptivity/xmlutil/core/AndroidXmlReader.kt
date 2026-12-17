package nl.adaptivity.xmlutil.core

import nl.adaptivity.xmlutil.XmlReader
import java.io.InputStream
import java.io.InputStreamReader

/** xmlutil's Android reader (XmlPullParser) on the JVM: the pure Kotlin KtXmlReader, same constructor. */
class AndroidXmlReader(stream: InputStream, encoding: String) :
    XmlReader by KtXmlReader(InputStreamReader(stream, encoding))
