/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package model;

/**
 *
 * @author loo chia hui
 */
public abstract class Question {
    private String questionId;
    private String courseCode;
    private String topic;
    private String prompt;
    private int points;
    
    public Question(String questionId,String courseCode,String topic,String prompt,int points){
        setQuestionId(questionId);
        setCourseCode(courseCode);
        setTopic(topic);
        setPrompt(prompt);
        setPoints(points);
    }
    
    public String getQuestionId(){
        return questionId;
    }
    
    public void setQuestionId(String questionId){
        if(questionId==null||questionId.trim().isEmpty()){
            throw new IllegalArgumentException("Question ID cannot be blank.");
        }
        this.questionId=questionId.trim();
    }
    
    public String getCourseCode(){
        return courseCode;
    }
    
    public void setCourseCode(String courseCode){
        if(courseCode==null||courseCode.trim().isEmpty()){
            throw new IllegalArgumentException("Course code cannot be blank.");
        }
        this.courseCode=courseCode.trim();
    }
    
    public String getTopic(){
        return topic;
    } 
    
    public void setTopic(String topic){
        if(topic==null||topic.trim().isEmpty()){
            throw new IllegalArgumentException("Topic cannot be blank.");
        }
        this.topic=topic.trim();
    }
    
    public String getPrompt(){
        return prompt;
    }
    
    public void setPrompt(String prompt){
        if(prompt==null||prompt.trim().isEmpty()){
            throw new IllegalArgumentException("Question prompt cannot be blank.");
        }
        this.prompt=prompt.trim();
    }
    
    public int getPoints(){
        return points;
    }
    
    public void setPoints(int points){
        if(points<=0){
            throw new IllegalArgumentException("Points must be greater than 0.");
        }
        this.points=points;
    }
    
    public abstract boolean evaluateAnswer(String userAnswer);
    
    public abstract String getQuestionType();
    
    @Override
    public String toString(){
        return "["+getQuestionType()+"] "+questionId+" ("+topic+", "+points+" pts): "+prompt;
    }
}
