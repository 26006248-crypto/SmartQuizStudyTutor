package member4;

import java.nio.file.Path;

public interface StudyBackend {
    enum Role { STUDENT, INSTRUCTOR }

    record Session(String userId, String name, Role role) {}
    record Question(String id, String course, String topic, int points,
                    String prompt, String[] options, String correctAnswer) {
        public boolean multipleChoice() { return options.length > 0; }
    }
    record Result(boolean correct, int earned, int maximum, String correctAnswer) {}

    Session signIn(String userId, Role role) throws Exception;
    Question[] questions() throws Exception;
    Result submit(Session student, String questionId, String answer) throws Exception;
    void logStudy(Session student, String course, String topic, int minutes, int focus) throws Exception;
    void saveQuestion(Session instructor, String existingId, Question question) throws Exception;
    void removeQuestion(Session instructor, String questionId) throws Exception;
    Path exportReport(Session instructor) throws Exception;
}
