/* 
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package model;

/**
 *
 * @author loo chia hui
 */
public class MCQQuestion extends Question {
    private String[]options;
    private String correctOption;
    
    public MCQQuestion(String questionId,String courseCode,String topic,String prompt,int points,String[]options,String correctOption){
        super(questionId,courseCode,topic,prompt,points);
        setOptions(options);
        setCorrectOption(correctOption);
    }
    
    public String[]getOptions(){
        return options;
    }
    
    public void setOptions(String[]options){
        if(options==null||options.length<2){
            throw new IllegalArgumentException("MCQ must have at least 2 options.");
        }
        this.options=new String[options.length];
        for(int i=0;i<options.length;i++){
            if(options[i]==null||options[i].trim().isEmpty()){
                throw new IllegalArgumentException("Option cannot br blank.");
            }
            this.options[i]=options[i].trim();
        }
    }
    public String getCorrectOption(){
    return correctOption;
    }

    public void setCorrectOption(String correctOption){
        if(correctOption==null||correctOption.trim().isEmpty()){
            throw new IllegalArgumentException("Correct option cannot be blank.");
        }
        this.correctOption=correctOption.trim();
    }

    @Override
    public boolean evaluateAnswer(String userAnswer){
        if(userAnswer==null){
            return false;
        }
        return userAnswer.trim().equalsIgnoreCase(correctOption);
    }

    @Override
    public String getQuestionType(){
        return "MCQ";
    }
}

