package member4;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import studyroom.StudyRoomPanel;

public final class TutorApp {

    private final StudyBackend backend;
    private final AIHelper ai;
    private final boolean demo;
    private final JFrame frame = new JFrame("Smart Quiz & Study Tutor");
    private final CardLayout navigation = new CardLayout();
    private final JPanel screen = new JPanel(navigation);
    private StudyBackend.Session session;

    public TutorApp(StudyBackend backend, AIHelper ai) {
        this(backend, ai, false);
    }

    private TutorApp(StudyBackend backend, AIHelper ai, boolean demo) {
        this.backend = backend;
        this.ai = ai;
        this.demo = demo;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(()
                -> new TutorApp(new QuizManagerBackend(), new AIHelper()).show()
        );
    }

    public void show() {
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setContentPane(screen);
        screen.add(login(), "login");
        frame.setMinimumSize(new Dimension(640, 500));
        frame.setSize(840, 620);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private JPanel login() {
        JPanel page = page("Smart Quiz & Study Tutor");
        JTextField id = new JTextField(16);
        JComboBox<StudyBackend.Role> role = new JComboBox<>(StudyBackend.Role.values());
        JPanel form = form();
        row(form, "Role", role);
        row(form, "User ID", id);
        JButton enter = new JButton("Sign in");
        row(form, "", enter);
        if (demo) {
            row(form, "Demo IDs", new JLabel("S001 (Student) · I001 (Instructor)"));
        }
        JPanel body = new JPanel(new BorderLayout());
        body.add(form, BorderLayout.NORTH);
        page.add(body, BorderLayout.CENTER);
        enter.addActionListener(event -> perform(() -> {
            session = backend.signIn(id.getText().trim(), (StudyBackend.Role) role.getSelectedItem());
            openWorkspace();
        }));
        id.addActionListener(event -> enter.doClick());
        return page;
    }

    private void openWorkspace() throws Exception {
        JPanel workspace = page(session.name() + " · " + session.role());
        JTabbedPane tabs = new JTabbedPane();
        if (session.role() == StudyBackend.Role.STUDENT) {
    QuizPanel quiz = new QuizPanel(backend.questions(), session);

    tabs.addTab("Quiz", quiz);
    tabs.addTab("Study tracker", studyTracker());
    tabs.addTab("Study Room", new StudyRoomPanel());

     } else {
    tabs.addTab("Question bank", questionBank());
     }
        workspace.add(tabs, BorderLayout.CENTER);
        JButton signOut = new JButton("Switch role");
        signOut.addActionListener(event -> {
            session = null;
            navigation.show(screen, "login");
            screen.remove(workspace);
        });
        workspace.add(signOut, BorderLayout.SOUTH);
        screen.add(workspace, "workspace");
        navigation.show(screen, "workspace");
    }

    private final class QuizPanel extends JPanel {

        private final StudyBackend.Question[] questions;
        private final StudyBackend.Session student;
        private final boolean[] used;
        private final JLabel progress = new JLabel();
        private final JTextArea prompt = textArea(3, false);
        private final JTextField written = new JTextField();
        private final JComboBox<String> choices = new JComboBox<>();
        private final JPanel answer = new JPanel(new CardLayout());
        private final JButton submit = new JButton("Submit");
        private final JButton explain = new JButton("Explain this mistake");
        private final JButton next = new JButton("Next question");
        private final JLabel status = new JLabel(" ");
        private final JTextArea explanation = textArea(6, false);
        private int index = -1;
        private int attempted;
        private boolean preferSameTopic;
        private String aiPrompt;

        QuizPanel(StudyBackend.Question[] questions, StudyBackend.Session student) {
            super(new BorderLayout(8, 8));
            this.questions = questions;
            this.student = student;
            used = new boolean[questions.length];
            JPanel controls = new JPanel(new GridLayout(0, 1, 4, 4));
            controls.add(progress);
            controls.add(new JScrollPane(prompt));
            answer.add(written, "text");
            answer.add(choices, "options");
            controls.add(answer);
            JPanel buttons = new JPanel();
            buttons.add(submit);
            buttons.add(explain);
            buttons.add(next);
            controls.add(buttons);
            controls.add(status);
            add(controls, BorderLayout.NORTH);
            add(new JScrollPane(explanation), BorderLayout.CENTER);
            submit.addActionListener(event -> perform(this::submitAnswer));
            explain.addActionListener(event -> requestExplanation());
            next.addActionListener(event -> advance());
            written.addActionListener(event -> {
                if (submit.isEnabled()) {
                    submit.doClick();
                }
            });
            advance();
        }

        private void advance() {
            String topic = preferSameTopic && index >= 0 ? questions[index].topic() : "";
            int candidate = -1;
            for (int i = 0; i < questions.length; i++) {
                if (used[i]) {
                    continue;
                }
                if (candidate < 0) {
                    candidate = i;
                }
                if (questions[i].topic().equalsIgnoreCase(topic)) {
                    candidate = i;
                    break;
                }
            }
            index = candidate;
            aiPrompt = null;
            explanation.setText("");
            status.setText(" ");
            submit.setEnabled(index >= 0);
            explain.setEnabled(false);
            next.setEnabled(false);
            if (index < 0) {
                progress.setText(attempted + " / " + questions.length + " answered");
                prompt.setText(questions.length == 0 ? "No questions available." : "Quiz complete.");
                answer.setVisible(false);
                return;
            }
            StudyBackend.Question question = questions[index];
            progress.setText((attempted + 1) + " / " + questions.length + "  ·  "
                    + question.course() + "  ·  " + question.topic() + "  ·  " + question.points() + " points");
            prompt.setText(question.prompt());
            written.setText("");
            choices.setModel(new DefaultComboBoxModel<>(question.options()));
            choices.setSelectedIndex(-1);
            ((CardLayout) answer.getLayout()).show(answer, question.multipleChoice() ? "options" : "text");
        }

        private void submitAnswer() throws Exception {
            StudyBackend.Question question = questions[index];
            String value = written.getText().trim();
            if (question.multipleChoice()) {
                if (choices.getSelectedIndex() < 0) {
                    throw new IllegalArgumentException("Select an option.");
                }
                value = Character.toString((char) ('A' + choices.getSelectedIndex()));
            }
            if (value.isBlank()) {
                throw new IllegalArgumentException("Enter an answer.");
            }
            StudyBackend.Result result = backend.submit(student, question.id(), value);
            used[index] = true;
            attempted++;
            preferSameTopic = !result.correct();
            status.setText((result.correct() ? "Correct" : "Incorrect · Correct answer: " + result.correctAnswer())
                    + " · " + result.earned() + "/" + result.maximum());
            submit.setEnabled(false);
            next.setEnabled(true);
            if (!result.correct()) {
                StringBuilder details = new StringBuilder();
                for (String option : question.options()) {
                    details.append('\n').append(option);
                }
                aiPrompt = "Explain this quiz mistake in a few sentences suitable for a beginner.\n"
                        + "Question: " + question.prompt() + details + "\nSubmitted answer: " + value
                        + "\nCorrect answer: " + result.correctAnswer();
                explain.setEnabled(true);
            }
        }

        private void requestExplanation() {
            String requested = aiPrompt;
            explain.setEnabled(false);
            explanation.setText("Requesting an explanation…");
            new SwingWorker<String, Void>() {
                @Override
                protected String doInBackground() throws AIServiceException {
                    return ai.ask(requested);
                }

                @Override
                protected void done() {
                    if (aiPrompt != requested || !QuizPanel.this.isDisplayable()) {
                        return;
                    }
                    try {
                        explanation.setText(get());
                    } catch (InterruptedException failure) {
                        Thread.currentThread().interrupt();
                        explanation.setText("Explanation interrupted. You can continue the quiz.");
                        explain.setEnabled(true);
                    } catch (ExecutionException failure) {
                        explanation.setText(failure.getCause().getMessage() + " You can continue the quiz.");
                        explain.setEnabled(true);
                    }
                    explanation.setCaretPosition(0);
                }
            }.execute();
        }
    }

    private JPanel studyTracker() {
        JPanel page = page("Log a study session");
        JPanel form = form();
        JTextField course = new JTextField();
        JTextField topic = new JTextField();
        JTextField minutes = new JTextField();
        JTextField focus = new JTextField();
        row(form, "Course code", course);
        row(form, "Topic", topic);
        row(form, "Minutes", minutes);
        row(form, "Focus (0–100)", focus);
        JButton save = new JButton("Save session");
        JLabel status = new JLabel(" ");
        row(form, "", save);
        row(form, "", status);
        JPanel body = new JPanel(new BorderLayout());
        body.add(form, BorderLayout.NORTH);
        page.add(body, BorderLayout.CENTER);
        save.addActionListener(event -> perform(() -> {
            backend.logStudy(session, course.getText().trim(), topic.getText().trim(),
                    number(minutes, "Minutes"), number(focus, "Focus"));
            status.setText("Study session saved.");
            minutes.setText("");
            focus.setText("");
        }));
        return page;
    }

    private JPanel questionBank() throws Exception {
        JPanel page = new JPanel(new BorderLayout(8, 8));
        QuestionList model = new QuestionList();
        JList<StudyBackend.Question> list = new JList<>(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        DefaultListCellRenderer renderer = new DefaultListCellRenderer();
        list.setCellRenderer((owner, item, index, selected, focused)
                -> renderer.getListCellRendererComponent(owner, item == null ? ""
                        : item.id() + " · " + item.topic() + " · " + item.prompt(), index, selected, focused));
        refresh(model);
        page.add(new JScrollPane(list), BorderLayout.CENTER);
        JButton create = new JButton("Add");
        JButton edit = new JButton("Edit");
        JButton delete = new JButton("Delete");
        JButton export = new JButton("Export report");
        edit.setEnabled(false);
        delete.setEnabled(false);
        list.addListSelectionListener(event -> {
            edit.setEnabled(list.getSelectedValue() != null);
            delete.setEnabled(list.getSelectedValue() != null);
        });
        create.addActionListener(event -> perform(() -> editQuestion(null, model)));
        edit.addActionListener(event -> perform(() -> editQuestion(list.getSelectedValue(), model)));
        delete.addActionListener(event -> perform(() -> {
            StudyBackend.Question selected = list.getSelectedValue();
            if (selected != null && JOptionPane.showConfirmDialog(frame, "Delete " + selected.id() + "?",
                    "Delete question", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                backend.removeQuestion(session, selected.id());
                refresh(model);
            }
        }));
        export.addActionListener(event -> perform(() -> JOptionPane.showMessageDialog(frame,
                "Report exported to:\n" + backend.exportReport(session))));
        JPanel actions = new JPanel();
        actions.add(create);
        actions.add(edit);
        actions.add(delete);
        actions.add(export);
        page.add(actions, BorderLayout.SOUTH);
        return page;
    }

    private void editQuestion(StudyBackend.Question existing, QuestionList model)
            throws Exception {
        JTextField id = new JTextField(existing == null ? "" : existing.id(), 25);
        JTextField course = new JTextField(existing == null ? "" : existing.course());
        JTextField topic = new JTextField(existing == null ? "" : existing.topic());
        JTextField points = new JTextField(existing == null ? "" : Integer.toString(existing.points()));
        JTextArea prompt = textArea(3, true);
        JTextArea options = textArea(4, true);
        JTextField answer = new JTextField(existing == null ? "" : existing.correctAnswer());
        if (existing != null) {
            id.setEditable(false);
            prompt.setText(existing.prompt());
            options.setText(String.join("\n", existing.options()));
        }
        JPanel fields = form();
        row(fields, "Question ID", id);
        row(fields, "Course code", course);
        row(fields, "Topic", topic);
        row(fields, "Points", points);
        row(fields, "Prompt", new JScrollPane(prompt));
        row(fields, "Options (one per line, blank for short answer)", new JScrollPane(options));
        row(fields, "Correct answer (option letter for MCQ)", answer);
        while (JOptionPane.showConfirmDialog(frame, fields, existing == null ? "Add question" : "Edit question",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            try {
                String[] items = options.getText().isBlank() ? new String[0] : options.getText().strip().split("\\R");
                for (int i = 0; i < items.length; i++) {
                    String option = items[i].strip().replaceFirst("^[A-Za-z]:\\s*", "");
                    if (option.isBlank()) {
                        throw new IllegalArgumentException("Options cannot be blank.");
                    }
                    items[i] = (char) ('A' + i) + ": " + option;
                }
                String correct = answer.getText().trim();
                if (items.length > 0) {
                    correct = correct.toUpperCase(java.util.Locale.ROOT);
                }
                backend.saveQuestion(session, existing == null ? null : existing.id(),
                        new StudyBackend.Question(id.getText().trim(), course.getText().trim(),
                                topic.getText().trim(), number(points, "Points"), prompt.getText().trim(),
                                items, correct));
            } catch (Exception failure) {
                showError(failure);
                continue;
            }
            refresh(model);
            return;
        }
    }

    private void refresh(QuestionList model) throws Exception {
        model.replace(backend.questions());
    }

    private static final class QuestionList extends AbstractListModel<StudyBackend.Question> {

        private StudyBackend.Question[] questions = new StudyBackend.Question[0];

        @Override
        public int getSize() {
            return questions.length;
        }

        @Override
        public StudyBackend.Question getElementAt(int index) {
            return questions[index];
        }

        void replace(StudyBackend.Question[] updated) {
            int oldSize = questions.length;
            questions = updated;
            int shared = Math.min(oldSize, updated.length);
            if (shared > 0) {
                fireContentsChanged(this, 0, shared - 1);
            }
            if (updated.length > oldSize) {
                fireIntervalAdded(this, oldSize, updated.length - 1);
            }
            if (updated.length < oldSize) {
                fireIntervalRemoved(this, updated.length, oldSize - 1);
            }
        }
    }

    private static JPanel page(String title) {
        JPanel page = new JPanel(new BorderLayout(8, 8));
        page.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        JLabel heading = new JLabel(title);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 22f));
        page.add(heading, BorderLayout.NORTH);
        return page;
    }

    private static JPanel form() {
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        return form;
    }

    private static void row(JPanel form, String label, JComponent field) {
        JPanel row = new JPanel(new BorderLayout(8, 4));
        JLabel caption = new JLabel(label);
        caption.setLabelFor(field);
        row.add(caption, BorderLayout.WEST);
        row.add(field, BorderLayout.CENTER);
        row.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
        form.add(row);
    }

    private static JTextArea textArea(int rows, boolean editable) {
        JTextArea text = new JTextArea(rows, 24);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setEditable(editable);
        return text;
    }

    private static int number(JTextField field, String label) {
        try {
            return Integer.parseInt(field.getText().trim());
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException(label + " must be a whole number.");
        }
    }

    private void showError(Exception failure) {
        String message = failure.getMessage();
        JOptionPane.showMessageDialog(frame, message == null ? "The operation failed." : message,
                "Unable to continue", JOptionPane.ERROR_MESSAGE);
    }

    private void perform(Action action) {
        try {
            action.run();
        } catch (Exception failure) {
            showError(failure);
        }
    }

    @FunctionalInterface
    private interface Action {

        void run() throws Exception;
    }
}
