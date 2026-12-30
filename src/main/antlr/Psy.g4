grammar Psy;
file: inclusion* typeDef* component+ 'experiment' identifier ('for' root=identifier)? '{'
      ('seed' seedValue=NUM ';')? ('repeat' repetitions=NUM ';')? change* 'run' duration 'step' duration ';' '}' EOF;
inclusion: 'import' qualified ';';
qualified: identifier ('.' (identifier | 'memory'))+;
library: inclusion* typeDef* component EOF;
component: ('module'|'agent'|'environment') identifier '{' (decl | instance)+ ('continuous' '{' equation+ '}')? connection* trigger* handler* fading* '}';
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
    | NUM
    | path
    | expr op=('*'|'/') expr
    | expr op=('+'|'-') expr;
change: 'at' duration path '=' value ';';
interval: duration | path;
duration: NUM unit=('s'|'ms');
identifier: ID | 'decay' | 'agent' | 'import' | 'real' | 'type' | 'time' | 'strict' | 'clamp' | 'delay' | 'pulse' | 'environment';
ID: [a-zA-Z_][a-zA-Z_0-9]*;
NUM: [0-9]+ ('.' [0-9]+)?;
COMMENT: '//' ~[\r\n]* -> skip;
WS: [ \t\r\n]+ -> skip;
