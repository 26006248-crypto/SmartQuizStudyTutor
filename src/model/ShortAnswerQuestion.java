/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package model;

/**
 *
 * @author loo chia hui
 */
public class ShortAnswerQuestion extends Question{
    private String expectedAnswer;
    
    public ShortAnswerQuestion(String questionId,String courseCode,String topic,String prompt,int points,String expectedAnswer){
        super(questionId,courseCode,topic,prompt,points);
        setExpectedAnswer(expectedAnswer);
    }
    
    public String getExpectedAnswer(){
        return expectedAnswer;
    }
    
    public void setExpectedAnswer(String expectedAnswer){
        if(expectedAnswer==null||expectedAnswer.trim().isEmpty()){
            throw new IllegalArgumentException("Expected answer cannot be blank.");
        }
        this.expectedAnswer=expectedAnswer.trim();
    }
    
    @Override
    public boolean evaluateAnswer(String userAnswer){
        if(userAnswer==null){
            return false;
        }
        return userAnswer.trim().equalsIgnoreCase(expectedAnswer);
    }
    
    @Override
    public String getQuestionType(){
        return "SHORT";
    }
}
