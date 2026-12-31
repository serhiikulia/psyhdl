grammar Psy;
file: inclusion* typeDef* (component+ social? | social) 'experiment' identifier ('for' root=identifier)? '{'
      ('seed' seedValue=NUM ';')? ('repeat' repetitions=NUM ';')? change* assertion* 'run' duration 'step' duration ';' assertion* '}' EOF;
social: 'population' group=identifier '[' size=NUM ']' 'of' member=identifier ';'
        'network' name=identifier '{' ('input' 'signal' shared+=identifier ';')*
        'connect' target=identifier 'randomly' 'probability' chance=NUM ';'
        ('spread' source=identifier '->' destination=identifier ('per' period=duration)? ';')?
        'relationship' '{' setting+ '}' '}';
assertion: 'assert' (kind='always' predicate
                  | kind='eventually' 'within' interval predicate
                  | kind='on' path '{' 'eventually' 'within' interval predicate '}'
                  | kind='probability' predicate comparison NUM ';');
predicate: '{' condition ';' '}';
condition: '!' condition
         | '(' condition ')'
         | 'fired' '(' path ')'
         | expr comparison expr
         | condition op='&&' condition
         | condition op='||' condition;
comparison: '<' | '>' | '<=' | '>=' | '==' | '!=';
inclusion: 'import' qualified ';';
qualified: identifier ('.' (identifier | 'memory'))+;
library: inclusion* typeDef* component EOF;
component: ('module'|'agent'|'environment') identifier '{' (decl | instance | machine)+ ('continuous' '{' equation+ '}')? connection* trigger* handler* fading* '}';
machine: 'machine' name=identifier '{' 'initial' startState=identifier ';' modeDecl+ transition* '}';
modeDecl: 'state' identifier ';';
transition: 'transition' source=identifier '->' target=identifier ('when' condition | 'after' interval) ';';
fading: 'decay' path 'half_life' interval ';';
instance: type=identifier name=identifier (';' | '{' setting+ '}' ';'?);
setting: identifier '=' (value | distribution | duration) ';';
path: identifier ('.' identifier)*;
connection: source=path arrow=('->'|'-|') target=path ('weight' (value | parameter=path))? ('delay' lag=interval)? ('pulse' width=interval)? ';';
trigger: ('when' path 'crosses' direction=('above'|'below') value | 'after' interval)
         '{' ('emit' eventName=identifier deferred? ';' | 'choose' '{' branch+ '}') '}';
branch: NUM '%' ':' 'emit' identifier deferred? ';';
handler: 'on' path '{' action+ '}';
action: path '+=' expr ';' | 'emit' identifier deferred ';';
deferred: 'after' interval;
typeDef: 'type' identifier '=' baseType ';';
baseType: 'real' ('[' value '..' value ']')? | 'time';
annotation: ':' (baseType | identifier) modeName=('clamp'|'strict')?;
decl: (kind=('state'|'memory') identifier annotation? '=' value
     | kind='parameter' identifier annotation? '=' (value | distribution | duration)
     | kind='input' 'signal' identifier annotation?) ';';
distribution: 'normal' '(' value ',' value ')';
value: '-'? NUM;
equation: 'd' '(' identifier ')' '/' 'dt' '=' expr ';';
expr: '-' expr
    | '(' expr ')'
    | duration
    | NUM
    | path
    | expr op=('*'|'/') expr
    | expr op=('+'|'-') expr;
change: 'at' duration path '=' value ';';
interval: duration | path;
duration: NUM unit=('s'|'ms'|'min'|'h'|'day'|'week'|'year');
identifier: ID | 'min' | 'h' | 'day' | 'week' | 'year' | 'per' | 'population' | 'network' | 'connect' | 'of' | 'randomly' | 'relationship' | 'spread' | 'decay' | 'agent' | 'import' | 'real' | 'type' | 'time' | 'strict' | 'clamp' | 'delay' | 'pulse' | 'environment' | 'assert' | 'always' | 'eventually' | 'within' | 'probability' | 'fired' | 'machine' | 'initial' | 'transition';
ID: [a-zA-Z_][a-zA-Z_0-9]*;
NUM: [0-9]+ ('.' [0-9]+)?;
COMMENT: '//' ~[\r\n]* -> skip;
WS: [ \t\r\n]+ -> skip;
