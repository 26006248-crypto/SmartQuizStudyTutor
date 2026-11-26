/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package model;

/**
 *
 * @author loo chia hui
 */
public class Instructor extends User{
    
    public Instructor(String userId,String name){
        super(userId,name);
    }
    
    @Override
    public String getRoleSummary(){
        return "Instructor ("+getUserId()+"): "+getName();
    }
    
    @Override
    public boolean canManageQuestions(){
        return true;
    }
}
