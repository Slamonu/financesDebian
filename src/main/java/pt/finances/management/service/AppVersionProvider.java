package pt.finances.management.service;

import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

@Component
public class AppVersionProvider {

    private static final String FALLBACK_VERSION = "dev";

    private final String version;

    public AppVersionProvider() {
        this.version = resolveVersion();
    }

    public String version() {
        return version;
    }

    private String resolveVersion() {
        return Optional.ofNullable(getClass().getPackage().getImplementationVersion())
                .filter(candidate -> !candidate.isBlank())
                .or(this::readLocalPomVersion)
                .orElse(FALLBACK_VERSION);
    }

    private Optional<String> readLocalPomVersion() {
        Path currentDirectory = Path.of("").toAbsolutePath();
        while (currentDirectory != null) {
            Path pom = currentDirectory.resolve("pom.xml");
            if (Files.isRegularFile(pom)) {
                return readProjectVersion(pom);
            }
            currentDirectory = currentDirectory.getParent();
        }
        return Optional.empty();
    }

    private Optional<String> readProjectVersion(Path pom) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);

            Element project = factory.newDocumentBuilder().parse(pom.toFile()).getDocumentElement();
            for (int index = 0; index < project.getChildNodes().getLength(); index++) {
                Node child = project.getChildNodes().item(index);
                if (child instanceof Element element && "version".equals(element.getTagName())) {
                    String projectVersion = element.getTextContent().trim();
                    if (!projectVersion.isBlank()) {
                        return Optional.of(projectVersion);
                    }
                }
            }
        } catch (IOException | ParserConfigurationException | SAXException ignored) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}
