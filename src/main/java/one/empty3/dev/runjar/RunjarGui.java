package one.empty3.dev.runjar;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Swing desktop GUI for runjar (compiled as a separate native binary: runjar-gui / runjar-gui.exe).
 * Supports the same CLI options (e.g. --group &lt;groupId&gt;, -r, -J, --no-cache).
 */
public final class RunjarGui {

    private final CliArgs baseArgs;
    private final MavenCentralClient mavenClient = new MavenCentralClient();
    private final ClasspathResolver resolver = new ClasspathResolver();
    private final JavaLauncher launcher = new JavaLauncher();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicReference<JavaLauncher.RunningProcess> activeProcess = new AtomicReference<>();

    private JFrame frame;
    private JTextField groupField;
    private JCheckBox noCacheCheck;
    private JButton searchButton;
    private JLabel statusLabel;

    private JTextField artifactFilterField;
    private DefaultListModel<MavenCentralClient.ArtifactInfo> artifactListModel;
    private JList<MavenCentralClient.ArtifactInfo> artifactList;
    private DefaultComboBoxModel<String> versionComboModel;
    private JComboBox<String> versionCombo;
    private JButton loadVersionsButton;
    private JButton scanButton;

    private JTextField mainFilterField;
    private DefaultListModel<String> mainListModel;
    private JList<String> mainList;

    private JTextField appArgsField;
    private JTextField jvmArgsField;
    private JButton runButton;
    private JButton stopButton;
    private JButton clearButton;
    private JTextArea consoleArea;

    private List<MavenCentralClient.ArtifactInfo> allArtifacts = List.of();
    private List<String> allMainClasses = List.of();
    private String resolvedCoordinate;
    private String resolvedClasspath;

    public RunjarGui(CliArgs baseArgs) {
        this.baseArgs = baseArgs;
    }

    public static void main(String[] args) {
        ensureJavaHome();

        CliArgs cliArgs;
        try {
            cliArgs = CliArgs.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            System.err.println("Run 'runjar-gui --help' for usage.");
            System.exit(2);
            return;
        }

        if (cliArgs.help()) {
            System.out.print(CliArgs.usage().replace("runjar ", "runjar-gui "));
            return;
        }
        if (cliArgs.version()) {
            System.out.println("runjar-gui " + CliArgs.VERSION);
            return;
        }

        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            new RunjarGui(cliArgs).show();
        });
    }

    /**
     * Native images do not define {@code java.home}, but AWT needs it to read
     * {@code <java.home>/lib/fontconfig.bfc} ({@code sun.awt.FontConfiguration} fails with
     * "java.home property not set" or "Fontconfig head is null" otherwise). The native build
     * ships that file next to the executable, so {@code java.home} points at the install
     * directory; a JDK referenced by JAVA_HOME/GRAALVM_HOME is used as a fallback.
     */
    private static void ensureJavaHome() {
        if (System.getProperty("java.home") != null) {
            return;
        }
        List<Path> candidates = new ArrayList<>();
        Path installDir = installDirectory();
        if (installDir != null) {
            candidates.add(installDir);
        }
        for (String env : List.of("JAVA_HOME", "GRAALVM_HOME")) {
            String value = System.getenv(env);
            if (value != null && !value.isBlank()) {
                candidates.add(Path.of(value));
            }
        }
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate.resolve("lib").resolve("fontconfig.bfc"))) {
                System.setProperty("java.home", candidate.toString());
                return;
            }
        }
        System.setProperty("java.home", installDir != null ? installDir.toString() : "");
    }

    private static Path installDirectory() {
        try {
            return ProcessHandle.current().info().command()
                    .map(Path::of)
                    .map(Path::toAbsolutePath)
                    .map(Path::getParent)
                    .orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void show() {
        frame = new JFrame("runjar GUI — Maven Main Class Runner");
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setMinimumSize(new Dimension(920, 640));
        frame.setPreferredSize(new Dimension(1120, 740));
        frame.setLayout(new BorderLayout(8, 8));

        frame.add(buildTopBar(), BorderLayout.NORTH);
        frame.add(buildCenterArea(), BorderLayout.CENTER);
        frame.add(buildStatusBar(), BorderLayout.SOUTH);

        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                stopRunningProcess();
                executor.shutdownNow();
            }
        });

        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        if (baseArgs.artifact() != null) {
            scanArtifactCoordinate(baseArgs.artifact());
        } else {
            loadGroupArtifacts();
        }

        if (Boolean.getBoolean("runjar.gui.trace")) {
            javax.swing.Timer traceTimer = new javax.swing.Timer(4000, e -> {
                if (!allArtifacts.isEmpty()) {
                    artifactList.setSelectedIndex(0);
                }
                appendConsole("[trace] Exercised Swing/AWT components.\n");
                frame.dispose();
                executor.shutdownNow();
                System.exit(0);
            });
            traceTimer.setRepeats(false);
            traceTimer.start();
        }
    }

    private JPanel buildTopBar() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(4, 8, 0, 8));

        panel.add(new JLabel("Maven Group:"));
        String initialGroup = baseArgs.browseGroup() != null
                ? baseArgs.browseGroup()
                : InteractiveBrowser.DEFAULT_GROUP;
        groupField = new JTextField(initialGroup, 26);
        groupField.addActionListener(e -> loadGroupArtifacts());
        panel.add(groupField);

        searchButton = new JButton("Search Group");
        searchButton.addActionListener(e -> loadGroupArtifacts());
        panel.add(searchButton);

        noCacheCheck = new JCheckBox("Bypass cache", baseArgs.noCache());
        panel.add(noCacheCheck);

        return panel;
    }

    private JSplitPane buildCenterArea() {
        JSplitPane listsSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildArtifactsPanel(), buildMainsPanel());
        listsSplit.setResizeWeight(0.48);
        listsSplit.setDividerLocation(500);

        JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, listsSplit, buildRunAndConsolePanel());
        verticalSplit.setResizeWeight(0.62);
        verticalSplit.setDividerLocation(420);
        return verticalSplit;
    }

    private JPanel buildArtifactsPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder("Artifacts"));

        artifactFilterField = new JTextField();
        artifactFilterField.setToolTipText("Filter artifacts...");
        addFilterListener(artifactFilterField, this::refreshArtifactList);

        JPanel filterRow = new JPanel(new BorderLayout(4, 0));
        filterRow.add(new JLabel("Filter:"), BorderLayout.WEST);
        filterRow.add(artifactFilterField, BorderLayout.CENTER);
        panel.add(filterRow, BorderLayout.NORTH);

        artifactListModel = new DefaultListModel<>();
        artifactList = new JList<>(artifactListModel);
        artifactList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        artifactList.setCellRenderer(new ArtifactRenderer());
        artifactList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                onArtifactSelected();
            }
        });
        artifactList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    scanSelectedArtifact();
                }
            }
        });
        panel.add(new JScrollPane(artifactList), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        bottom.add(new JLabel("Version:"));
        versionComboModel = new DefaultComboBoxModel<>();
        versionCombo = new JComboBox<>(versionComboModel);
        versionCombo.setPreferredSize(new Dimension(170, 26));
        bottom.add(versionCombo);

        loadVersionsButton = new JButton("All versions");
        loadVersionsButton.addActionListener(e -> loadAllVersionsForSelected());
        bottom.add(loadVersionsButton);

        scanButton = new JButton("Scan main classes");
        scanButton.addActionListener(e -> scanSelectedArtifact());
        bottom.add(scanButton);

        panel.add(bottom, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildMainsPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder("Main Classes"));

        mainFilterField = new JTextField();
        mainFilterField.setToolTipText("Filter main classes...");
        addFilterListener(mainFilterField, this::refreshMainList);

        JPanel filterRow = new JPanel(new BorderLayout(4, 0));
        filterRow.add(new JLabel("Filter:"), BorderLayout.WEST);
        filterRow.add(mainFilterField, BorderLayout.CENTER);
        panel.add(filterRow, BorderLayout.NORTH);

        mainListModel = new DefaultListModel<>();
        mainList = new JList<>(mainListModel);
        mainList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        mainList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    runSelectedMainClass();
                }
            }
        });
        panel.add(new JScrollPane(mainList), BorderLayout.CENTER);

        return panel;
    }

    private JPanel buildRunAndConsolePanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder("Execution & Console"));

        JPanel controls = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(3, 4, 3, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 0;
        controls.add(new JLabel("App args:"), gbc);

        appArgsField = new JTextField(String.join(" ", baseArgs.appArgs()));
        gbc.gridx = 1;
        gbc.weightx = 1.0;
        controls.add(appArgsField, gbc);

        gbc.gridx = 2;
        gbc.weightx = 0;
        controls.add(new JLabel("JVM args:"), gbc);

        jvmArgsField = new JTextField(String.join(" ", baseArgs.jvmArgs()));
        gbc.gridx = 3;
        gbc.weightx = 0.7;
        controls.add(jvmArgsField, gbc);

        runButton = new JButton("Run");
        runButton.addActionListener(e -> runSelectedMainClass());
        gbc.gridx = 4;
        gbc.weightx = 0;
        controls.add(runButton, gbc);

        stopButton = new JButton("Stop");
        stopButton.setEnabled(false);
        stopButton.addActionListener(e -> stopRunningProcess());
        gbc.gridx = 5;
        controls.add(stopButton, gbc);

        clearButton = new JButton("Clear");
        clearButton.addActionListener(e -> consoleArea.setText(""));
        gbc.gridx = 6;
        controls.add(clearButton, gbc);

        panel.add(controls, BorderLayout.NORTH);

        consoleArea = new JTextArea();
        consoleArea.setEditable(false);
        consoleArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        panel.add(new JScrollPane(consoleArea), BorderLayout.CENTER);

        return panel;
    }

    private JPanel buildStatusBar() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(2, 10, 6, 10));
        statusLabel = new JLabel("Ready");
        panel.add(statusLabel, BorderLayout.WEST);
        return panel;
    }

    private void loadGroupArtifacts() {
        String group = groupField.getText().trim();
        if (group.isEmpty()) {
            JOptionPane.showMessageDialog(frame, "Please enter a Maven groupId.", "runjar GUI", JOptionPane.WARNING_MESSAGE);
            return;
        }
        boolean noCache = noCacheCheck.isSelected();
        setBusy(true, "Searching Maven Central for group '" + group + "'...");

        executor.submit(() -> {
            try {
                List<MavenCentralClient.ArtifactInfo> found = mavenClient.listArtifacts(group, noCache, baseArgs.verbose());
                SwingUtilities.invokeLater(() -> {
                    allArtifacts = found;
                    refreshArtifactList();
                    setBusy(false, "Found " + found.size() + " artifact(s) in '" + group + "'.");
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    setBusy(false, "Search failed: " + ex.getMessage());
                    appendConsole("[error] " + ex.getMessage() + "\n");
                });
            }
        });
    }

    private void onArtifactSelected() {
        MavenCentralClient.ArtifactInfo selected = artifactList.getSelectedValue();
        versionComboModel.removeAllElements();
        if (selected != null) {
            versionComboModel.addElement(selected.latestVersion());
        }
    }

    private void loadAllVersionsForSelected() {
        MavenCentralClient.ArtifactInfo selected = artifactList.getSelectedValue();
        if (selected == null) {
            return;
        }
        setBusy(true, "Fetching versions for " + selected.groupAndArtifact() + "...");
        executor.submit(() -> {
            try {
                List<String> versions = mavenClient.listVersions(selected.groupId(), selected.artifactId(), baseArgs.verbose());
                SwingUtilities.invokeLater(() -> {
                    versionComboModel.removeAllElements();
                    for (String v : versions) {
                        versionComboModel.addElement(v);
                    }
                    setBusy(false, "Loaded " + versions.size() + " version(s) for " + selected.artifactId() + ".");
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    setBusy(false, "Failed to load versions: " + ex.getMessage());
                    appendConsole("[error] " + ex.getMessage() + "\n");
                });
            }
        });
    }

    private void scanSelectedArtifact() {
        MavenCentralClient.ArtifactInfo selected = artifactList.getSelectedValue();
        if (selected == null) {
            return;
        }
        String version = (String) versionCombo.getSelectedItem();
        if (version == null || version.isBlank()) {
            version = selected.latestVersion();
        }
        scanArtifactCoordinate(selected.groupId() + ":" + selected.artifactId() + ":" + version);
    }

    private void scanArtifactCoordinate(String coordinate) {
        boolean noCache = noCacheCheck.isSelected();
        setBusy(true, "Resolving & scanning " + coordinate + "...");
        appendConsole("[runjar] Resolving " + coordinate + " ...\n");

        executor.submit(() -> {
            try {
                CliArgs resolveArgs = new CliArgs(
                        coordinate, "", List.of(), baseArgs.repositories(), baseArgs.jvmArgs(),
                        baseArgs.projectDir(), baseArgs.javaExecutable(), baseArgs.gradleExecutable(),
                        baseArgs.browseGroup(), false, false, noCache, false, baseArgs.verbose(), false, false
                );
                String cp = resolver.resolve(resolveArgs);
                Path jar = MainClassScanner.findPrimaryJar(cp, coordinate);
                List<String> mains = jar != null ? MainClassScanner.findMainClasses(jar) : List.of();

                SwingUtilities.invokeLater(() -> {
                    resolvedCoordinate = coordinate;
                    resolvedClasspath = cp;
                    allMainClasses = mains;
                    refreshMainList();
                    if (!mains.isEmpty()) {
                        mainList.setSelectedIndex(0);
                    }
                    setBusy(false, "Found " + mains.size() + " main class(es) in " + coordinate + ".");
                    appendConsole("[runjar] Found " + mains.size() + " main class(es) in " + coordinate + ".\n");
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    setBusy(false, "Resolution failed: " + ex.getMessage());
                    appendConsole("[error] " + ex.getMessage() + "\n");
                });
            }
        });
    }

    private void runSelectedMainClass() {
        String mainClass = mainList.getSelectedValue();
        if (mainClass == null || resolvedClasspath == null || resolvedCoordinate == null) {
            JOptionPane.showMessageDialog(frame,
                    "Please scan an artifact and select a main class first.",
                    "runjar GUI", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (activeProcess.get() != null) {
            JOptionPane.showMessageDialog(frame,
                    "A process is already running. Click Stop first.",
                    "runjar GUI", JOptionPane.WARNING_MESSAGE);
            return;
        }

        List<String> appArgs = InteractiveBrowser.splitCommandArgs(appArgsField.getText().trim());
        List<String> jvmArgs = new ArrayList<>(InteractiveBrowser.splitCommandArgs(jvmArgsField.getText().trim()));
        CliArgs launchArgs = new CliArgs(
                resolvedCoordinate, mainClass, appArgs, baseArgs.repositories(), jvmArgs,
                baseArgs.projectDir(), baseArgs.javaExecutable(), baseArgs.gradleExecutable(),
                baseArgs.browseGroup(), false, false, noCacheCheck.isSelected(), false, baseArgs.verbose(), false, false
        );

        runButton.setEnabled(false);
        stopButton.setEnabled(true);
        statusLabel.setText("Running " + mainClass + " ...");
        appendConsole("\n=== Running " + mainClass + " (" + resolvedCoordinate + ") ===\n");

        executor.submit(() -> {
            JavaLauncher.RunningProcess running = null;
            try {
                running = launcher.start(launchArgs, resolvedClasspath, false);
                activeProcess.set(running);

                try (BufferedReader out = new BufferedReader(
                        new InputStreamReader(running.process().getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = out.readLine()) != null) {
                        String text = line + "\n";
                        SwingUtilities.invokeLater(() -> appendConsole(text));
                    }
                }
                int exitCode = running.process().waitFor();
                SwingUtilities.invokeLater(() -> {
                    appendConsole("=== Exited with code " + exitCode + " ===\n");
                    statusLabel.setText("Process exited with code " + exitCode);
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    appendConsole("[error] " + ex.getMessage() + "\n");
                    statusLabel.setText("Execution error: " + ex.getMessage());
                });
            } finally {
                if (running != null) {
                    running.cleanup();
                }
                activeProcess.set(null);
                SwingUtilities.invokeLater(() -> {
                    runButton.setEnabled(true);
                    stopButton.setEnabled(false);
                });
            }
        });
    }

    private void stopRunningProcess() {
        JavaLauncher.RunningProcess running = activeProcess.get();
        if (running != null && running.process().isAlive()) {
            running.process().destroyForcibly();
            appendConsole("\n[runjar] Process terminated by user.\n");
        }
    }

    private void refreshArtifactList() {
        String filter = artifactFilterField.getText().trim().toLowerCase(Locale.ROOT);
        artifactListModel.clear();
        for (MavenCentralClient.ArtifactInfo a : allArtifacts) {
            if (filter.isEmpty()
                    || a.groupAndArtifact().toLowerCase(Locale.ROOT).contains(filter)
                    || a.latestVersion().toLowerCase(Locale.ROOT).contains(filter)) {
                artifactListModel.addElement(a);
            }
        }
    }

    private void refreshMainList() {
        String filter = mainFilterField.getText().trim().toLowerCase(Locale.ROOT);
        mainListModel.clear();
        for (String m : allMainClasses) {
            if (filter.isEmpty() || m.toLowerCase(Locale.ROOT).contains(filter)) {
                mainListModel.addElement(m);
            }
        }
    }

    private void setBusy(boolean busy, String status) {
        searchButton.setEnabled(!busy);
        scanButton.setEnabled(!busy);
        loadVersionsButton.setEnabled(!busy);
        statusLabel.setText(status);
    }

    private void appendConsole(String text) {
        consoleArea.append(text);
        consoleArea.setCaretPosition(consoleArea.getDocument().getLength());
    }

    private static void addFilterListener(JTextField field, Runnable onChange) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) { onChange.run(); }
            @Override
            public void removeUpdate(DocumentEvent e) { onChange.run(); }
            @Override
            public void changedUpdate(DocumentEvent e) { onChange.run(); }
        });
    }

    private final class ArtifactRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof MavenCentralClient.ArtifactInfo a) {
                String currentGroup = groupField.getText().trim();
                String name = a.groupId().equals(currentGroup) ? a.artifactId() : a.groupAndArtifact();
                setText(name + "  [" + a.latestVersion() + "]  (" + a.versionCount() + "v, " + a.source() + ")");
            }
            return this;
        }
    }
}
