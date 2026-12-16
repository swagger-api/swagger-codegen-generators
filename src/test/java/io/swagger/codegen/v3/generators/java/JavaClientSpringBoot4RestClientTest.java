package io.swagger.codegen.v3.generators.java;

import io.swagger.codegen.v3.CodegenConstants;
import io.swagger.codegen.v3.DefaultGenerator;
import io.swagger.codegen.v3.config.CodegenConfigurator;
import io.swagger.codegen.v3.generators.AbstractCodegenTest;
import org.apache.commons.io.FileUtils;
import org.junit.rules.TemporaryFolder;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public class JavaClientSpringBoot4RestClientTest extends AbstractCodegenTest {

    private static final String LIBRARY = JavaClientCodegen.SPRING_BOOT_4_RESTCLIENT_LIBRARY;
    private static final String API_CLIENT = "/src/main/java/io/swagger/client/ApiClient.java";

    @Test(description = "the library is offered by the java client generator")
    public void testLibraryIsRegistered() {
        Assert.assertTrue(new JavaClientCodegen().supportedLibraries().containsKey(LIBRARY));
    }

    @Test(description = "generates a Maven and Gradle build, but no sbt, Android, Travis or Jackson 2 date helper files")
    public void testSupportingFiles() throws Exception {
        final TemporaryFolder folder = new TemporaryFolder();
        folder.create();
        final File output = generatePetstore(folder.getRoot(), LIBRARY, new HashMap<>());

        for (String expected : new String[]{"pom.xml", "build.gradle", "settings.gradle", "gradlew", "gradlew.bat",
                "gradle/wrapper/gradle-wrapper.properties", "README.md",
                "src/main/java/io/swagger/client/ApiClient.java",
                "src/main/java/io/swagger/client/auth/Authentication.java",
                "src/main/java/io/swagger/client/auth/HttpBasicAuth.java"}) {
            Assert.assertTrue(new File(output, expected).isFile(), "missing " + expected);
        }
        for (String unexpected : new String[]{"build.sbt", ".travis.yml", "gradle.properties", "src/main/AndroidManifest.xml",
                "src/main/java/io/swagger/client/RFC3339DateFormat.java", "src/main/java/io/swagger/client/StringUtil.java"}) {
            Assert.assertFalse(new File(output, unexpected).exists(), "unexpected " + unexpected);
        }

        folder.delete();
    }

    @Test(description = "generated code uses RestClient with Jackson 3 and contains no Jackson 2 databind types")
    public void testJackson3AndRestClient() throws Exception {
        final TemporaryFolder folder = new TemporaryFolder();
        folder.create();
        final File output = generatePetstore(folder.getRoot(), LIBRARY, new HashMap<>());

        final String apiClient = read(output, API_CLIENT);
        Assert.assertTrue(apiClient.contains("import org.springframework.web.client.RestClient;"));
        Assert.assertTrue(apiClient.contains("import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;"));
        Assert.assertTrue(apiClient.contains("import org.openapitools.jackson.nullable.JsonNullableJackson3Module;"));
        Assert.assertTrue(apiClient.contains("import tools.jackson.databind.json.JsonMapper;"));
        Assert.assertFalse(apiClient.contains("RestTemplate"));

        for (String jackson2 : new String[]{"com.fasterxml.jackson.databind", "com.fasterxml.jackson.datatype",
                "com.fasterxml.jackson.dataformat", "threetenbp", "RFC3339DateFormat"}) {
            Assert.assertEquals(filesContaining(output, "import " + jackson2), Collections.emptyList(), jackson2);
        }
        Assert.assertEquals(filesContaining(output, "com.fasterxml.jackson.core:jackson-databind"), Collections.emptyList());
        Assert.assertEquals(filesContaining(output, "jackson-jaxrs-json-provider"), Collections.emptyList());
        // model annotations stay on com.fasterxml.jackson.annotation in Jackson 3
        Assert.assertTrue(read(output, "/src/main/java/io/swagger/client/model/Pet.java")
                .contains("import com.fasterxml.jackson.annotation.JsonProperty;"));

        folder.delete();
    }

    @Test(description = "Spring Boot 4 and Java version options drive both Maven and Gradle builds")
    public void testVersionOptions() throws Exception {
        final TemporaryFolder folder = new TemporaryFolder();
        folder.create();
        final File output = generatePetstore(folder.getRoot(), LIBRARY, new HashMap<>());

        final String defaultPom = read(output, "/pom.xml");
        Assert.assertTrue(matches(defaultPom, "<artifactId>spring-boot-starter-parent</artifactId>\\s*<version>"
                + Pattern.quote(SpringCodegen.DEFAULT_SPRING_BOOT4_VERSION) + "</version>"));
        Assert.assertTrue(defaultPom.contains("<maven.compiler.release>"
                + SpringCodegen.DEFAULT_SPRING_BOOT4_JAVA_VERSION + "</maven.compiler.release>"));
        folder.delete();

        final TemporaryFolder customFolder = new TemporaryFolder();
        customFolder.create();
        final Map<String, Object> props = new HashMap<>();
        props.put(SpringCodegen.SPRING_BOOT4_VERSION, "4.0.9");
        props.put(SpringCodegen.SPRING_BOOT4_JAVA_VERSION, "21");
        final File customOutput = generatePetstore(customFolder.getRoot(), LIBRARY, props);

        final String pom = read(customOutput, "/pom.xml");
        Assert.assertTrue(matches(pom, "<artifactId>spring-boot-starter-parent</artifactId>\\s*<version>4\\.0\\.9</version>"));
        Assert.assertTrue(pom.contains("<maven.compiler.release>21</maven.compiler.release>"));
        final String gradle = read(customOutput, "/build.gradle");
        Assert.assertTrue(gradle.contains("spring_boot_version = \"4.0.9\""));
        Assert.assertTrue(gradle.contains("options.release = 21"));

        customFolder.delete();
    }

    @Test(description = "query values are encoded strictly, path variables are encoded and debug logging masks credentials")
    public void testUriEncodingAndLogMasking() throws Exception {
        final TemporaryFolder folder = new TemporaryFolder();
        folder.create();
        final File output = generatePetstore(folder.getRoot(), LIBRARY, new HashMap<>());

        final String apiClient = read(output, API_CLIENT);
        Assert.assertTrue(apiClient.contains("UriUtils.encode(value, StandardCharsets.UTF_8)"));
        Assert.assertTrue(apiClient.contains("builder.build(true).toUri()"));
        Assert.assertFalse(apiClient.contains("builder.build().toUri()"));
        for (String sensitive : new String[]{"\"authorization\"", "\"proxy-authorization\"", "\"cookie\"", "\"set-cookie\""}) {
            Assert.assertTrue(apiClient.contains(sensitive), sensitive);
        }
        Assert.assertTrue(apiClient.contains("maskHeaders(request.getHeaders())"));
        Assert.assertTrue(apiClient.contains("maskHeaders(response.getHeaders())"));
        Assert.assertTrue(apiClient.contains("maskUri(request.getURI())"));
        Assert.assertFalse(apiClient.contains("log.info(\"HTTP Headers: {}\", request.getHeaders())"));

        Assert.assertTrue(read(output, "/src/main/java/io/swagger/client/api/PetApi.java")
                .contains("UriComponentsBuilder.fromPath(\"/pet/{petId}\").encode().buildAndExpand(uriVariables)"));

        folder.delete();
    }

    @Test(description = "withXml switches model and build to Jackson 3 XML")
    public void testWithXml() throws Exception {
        final TemporaryFolder folder = new TemporaryFolder();
        folder.create();
        final Map<String, Object> props = new HashMap<>();
        props.put(CodegenConstants.WITH_XML, true);
        final File output = generatePetstore(folder.getRoot(), LIBRARY, props);

        Assert.assertTrue(read(output, "/src/main/java/io/swagger/client/model/Pet.java")
                .contains("import tools.jackson.dataformat.xml.annotation.*;"));
        Assert.assertTrue(read(output, API_CLIENT).contains("import org.springframework.http.converter.xml.JacksonXmlHttpMessageConverter;"));
        Assert.assertTrue(read(output, "/pom.xml").contains("<groupId>tools.jackson.dataformat</groupId>"));
        Assert.assertTrue(read(output, "/build.gradle").contains("tools.jackson.dataformat:jackson-dataformat-xml"));
        Assert.assertEquals(filesContaining(output, "import com.fasterxml.jackson.dataformat"), Collections.emptyList());

        // Jackson 3 write feature lives in XmlWriteFeature (ToXmlGenerator.Feature no longer exists)
        final String apiClient = read(output, API_CLIENT);
        Assert.assertTrue(apiClient.contains("import tools.jackson.dataformat.xml.XmlWriteFeature;"));
        Assert.assertTrue(apiClient.contains("XmlWriteFeature.WRITE_XML_DECLARATION"));
        Assert.assertFalse(apiClient.contains("ToXmlGenerator"));

        // JAXB annotations come from Jakarta, with the API dependency declared in both builds
        Assert.assertTrue(read(output, "/src/main/java/io/swagger/client/model/Pet.java")
                .contains("import jakarta.xml.bind.annotation.*;"));
        Assert.assertEquals(filesContaining(output, "javax.xml.bind"), Collections.emptyList());
        Assert.assertTrue(read(output, "/pom.xml").contains("<artifactId>jakarta.xml.bind-api</artifactId>"));
        Assert.assertTrue(read(output, "/build.gradle").contains("jakarta.xml.bind:jakarta.xml.bind-api"));

        folder.delete();
    }

    @Test(description = "the Spring-injected constructor takes a RestClient.Builder and gets the same Jackson 3 and buffering setup")
    public void testInjectedBuilderIsConfigured() throws Exception {
        final TemporaryFolder folder = new TemporaryFolder();
        folder.create();
        final File output = generatePetstore(folder.getRoot(), LIBRARY, new HashMap<>());

        final String apiClient = read(output, API_CLIENT);
        Assert.assertTrue(matches(apiClient, "@Autowired\\s+public ApiClient\\(RestClient\\.Builder restClientBuilder\\)"));
        Assert.assertTrue(apiClient.contains("this.restClient = buildRestClient(restClientBuilder);"));
        Assert.assertFalse(apiClient.contains("public ApiClient(RestClient restClient)"));
        Assert.assertTrue(apiClient.contains("this(RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()));"));
        Assert.assertTrue(apiClient.contains(".bufferContent((uri, method) -> true)"));
        Assert.assertFalse(apiClient.contains("BufferingClientHttpRequestFactory"));

        folder.delete();
    }

    @Test(description = "wildcard request content types such as */* are never sent as Content-Type")
    public void testWildcardContentTypeFallsBackToJson() throws Exception {
        final TemporaryFolder folder = new TemporaryFolder();
        folder.create();
        final File output = generatePetstore(folder.getRoot(), LIBRARY, new HashMap<>());

        final String apiClient = read(output, API_CLIENT);
        Assert.assertTrue(apiClient.contains("if (mediaType.isWildcardType() || mediaType.isWildcardSubtype()) {"));
        Assert.assertTrue(apiClient.contains("return firstConcrete != null ? firstConcrete : MediaType.APPLICATION_JSON;"));
        Assert.assertFalse(apiClient.contains("return MediaType.parseMediaType(contentTypes[0]);"));

        folder.delete();
    }

    @Test(description = "media types are not HTML-escaped and the README shows one example class")
    public void testMediaTypesAndReadmeExample() throws Exception {
        final TemporaryFolder folder = new TemporaryFolder();
        folder.create();
        final File output = generate(folder.getRoot(), "src/test/resources/3_0_0/spring-boot4-restclient-media-types.yaml");

        final String itemApi = read(output, "/src/main/java/io/swagger/client/api/ItemApi.java");
        Assert.assertTrue(itemApi.contains("\"application/xml; charset=utf-8\", \"application/json; charset=utf-8\""), itemApi);
        Assert.assertTrue(itemApi.contains("\"application/json; charset=utf-8\""), itemApi);
        Assert.assertFalse(itemApi.contains("&#x3D;"), itemApi);

        final String readme = read(output, "/README.md");
        Assert.assertEquals(count(readme, "public class ItemApiExample"), 1, readme);

        folder.delete();
    }

    @Test(description = "API docs use ApiClient and RestClientException, not the ApiException and Configuration classes of other libraries")
    public void testApiDocsUseRestClientTypes() throws Exception {
        final TemporaryFolder folder = new TemporaryFolder();
        folder.create();
        final File output = generatePetstore(folder.getRoot(), LIBRARY, new HashMap<>());

        final File docs = new File(output, "docs");
        final File[] apiDocs = docs.listFiles((dir, name) -> name.endsWith("Api.md"));
        Assert.assertNotNull(apiDocs);
        Assert.assertTrue(apiDocs.length > 0);
        for (File apiDoc : apiDocs) {
            final String doc = FileUtils.readFileToString(apiDoc, StandardCharsets.UTF_8);
            Assert.assertFalse(doc.contains("ApiException"), apiDoc.getName());
            Assert.assertFalse(doc.contains("Configuration.getDefaultApiClient()"), apiDoc.getName());
            Assert.assertTrue(doc.contains("catch (RestClientException e)"), apiDoc.getName());
            Assert.assertTrue(doc.contains("ApiClient defaultClient = new ApiClient();"), apiDoc.getName());
        }

        folder.delete();
    }

    @Test(description = "resttemplate keeps its Jackson 2 output and all build files (regression guard for shared code)")
    public void testRestTemplateKeepsJackson2() throws Exception {
        final TemporaryFolder folder = new TemporaryFolder();
        folder.create();
        final Map<String, Object> props = new HashMap<>();
        props.put(CodegenConstants.WITH_XML, true);
        final File output = generatePetstore(folder.getRoot(), "resttemplate", props);

        for (String expected : new String[]{"pom.xml", "build.gradle", "build.sbt", ".travis.yml", "gradle.properties", "gradlew",
                "src/main/java/io/swagger/client/RFC3339DateFormat.java"}) {
            Assert.assertTrue(new File(output, expected).isFile(), "missing " + expected);
        }
        Assert.assertTrue(read(output, API_CLIENT).contains("import org.springframework.web.client.RestTemplate;"));
        Assert.assertTrue(read(output, "/src/main/java/io/swagger/client/model/Pet.java")
                .contains("import com.fasterxml.jackson.dataformat.xml.annotation.*;"));
        Assert.assertTrue(read(output, "/src/main/java/io/swagger/client/model/Pet.java")
                .contains("import javax.xml.bind.annotation.*;"));
        Assert.assertEquals(filesContaining(output, "import tools.jackson."), Collections.emptyList());
        Assert.assertEquals(filesContaining(output, "jakarta.xml.bind"), Collections.emptyList());

        folder.delete();
    }

    private static File generate(File output, String spec) {
        final CodegenConfigurator configurator = new CodegenConfigurator()
            .setLang("java")
            .setLibrary(LIBRARY)
            .setInputSpecURL(spec)
            .setOutputDir(output.getAbsolutePath());
        new DefaultGenerator().opts(configurator.toClientOptInput()).generate();
        return output;
    }

    private static int count(String text, String needle) {
        int count = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + needle.length())) {
            count++;
        }
        return count;
    }

    private static File generatePetstore(File output, String library, Map<String, Object> additionalProperties) {
        final CodegenConfigurator configurator = new CodegenConfigurator()
            .setLang("java")
            .setLibrary(library)
            .setInputSpecURL("src/test/resources/3_0_0/petstore.yaml")
            .setOutputDir(output.getAbsolutePath());
        additionalProperties.forEach(configurator::addAdditionalProperty);
        new DefaultGenerator().opts(configurator.toClientOptInput()).generate();
        return output;
    }

    private static String read(File output, String relativePath) throws IOException {
        return FileUtils.readFileToString(new File(output, relativePath), StandardCharsets.UTF_8);
    }

    private static List<String> filesContaining(File output, String needle) throws IOException {
        try (Stream<Path> paths = Files.walk(output.toPath())) {
            final List<String> hits = new ArrayList<>();
            for (Path path : (Iterable<Path>) paths::iterator) {
                final String name = path.getFileName().toString();
                if (Files.isRegularFile(path) && (name.endsWith(".java") || name.equals("pom.xml") || name.equals("build.gradle"))
                        && new String(Files.readAllBytes(path), StandardCharsets.UTF_8).contains(needle)) {
                    hits.add(output.toPath().relativize(path).toString());
                }
            }
            return hits;
        }
    }

    private static boolean matches(String text, String regex) {
        return Pattern.compile(regex).matcher(text).find();
    }
}
